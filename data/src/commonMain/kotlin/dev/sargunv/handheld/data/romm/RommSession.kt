package dev.sargunv.handheld.data.romm

import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.SecretStore
import dev.sargunv.handheld.data.auth.RommCredentials
import dev.sargunv.handheld.data.auth.RommSignIn
import dev.sargunv.handheld.data.auth.UploadAccess
import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.data.cache.LibrarySync
import io.ktor.client.HttpClient
import io.ktor.http.encodeURLParameter
import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Whether the device is signed in to a RomM server: [Unknown], [SignedOut] or a [RommAccount]. */
sealed interface RommState {
  /** The stored credentials haven't been read yet. */
  data object Unknown : RommState

  data object SignedOut : RommState
}

/**
 * The device signed in to a RomM server with [credentials]. [client] is the one client for them,
 * which everything signed in shares and nothing closes.
 */
class RommAccount
internal constructor(val credentials: RommCredentials, val client: RommClient, saveRoot: File) :
  RommState {
  private val root =
    File(saveRoot, "${credentials.baseUrl.encodeURLParameter()}/${credentials.userId}")

  /** Where save sync keeps its record of each save it synced for this account. */
  val saveRecords = File(root, "records")

  /** Where save sync keeps the copies of this account's saves that it replaced. */
  val saveHistory = File(root, "history")
}

/** How the library's latest sync with the server went. */
enum class SyncStatus {
  NotStarted,
  /** Syncing into an empty cache, which fills in a piece at a time. */
  FirstSync,
  Syncing,
  Synced,
  /** The server couldn't be reached, or failed. */
  Failed,
  /** The server refused the device's token, so syncing waits for a new sign-in. */
  Unauthorized;

  /** Whether the sync has finished, one way or another. */
  val isDone: Boolean
    get() = this == Synced || this == Failed || this == Unauthorized
}

/**
 * The device's sign-in to a RomM server, for as long as the app runs, as [credentials] holds it.
 * While signed in, it syncs [library] with the server, at the sign-in and on [syncNow]. Signing out
 * stops the sync.
 *
 * @param saveRoot where save sync keeps each account's records and history, apart from the others'.
 * @param clock tells when each sync finishes.
 */
class RommSession(
  credentials: SecretStore<RommCredentials>,
  private val library: LibraryCache,
  saveRoot: File,
  scope: CoroutineScope,
  http: HttpClient,
  private val clock: Clock = Clock.System,
) {
  /** Signs in to a server, and out of it. */
  val signIn = RommSignIn(credentials, http)

  /**
   * Whether the device is signed in, and with what. A download begun with a sign-in's client
   * finishes after a sign-out.
   */
  val state: StateFlow<RommState> =
    credentials.value
      .map {
        if (it == null) RommState.SignedOut
        else RommAccount(it, RommClient(it.baseUrl, it.token, http), saveRoot)
      }
      .stateIn(scope, SharingStarted.Eagerly, RommState.Unknown)

  /** The signed-in account, or null while signed out or before the credentials have been read. */
  val account: RommAccount?
    get() = state.value as? RommAccount

  private val syncStatus = MutableStateFlow(SyncStatus.NotStarted)

  /** How the library's latest sync went, or [SyncStatus.NotStarted] while signed out. */
  val sync: StateFlow<SyncStatus> = syncStatus.asStateFlow()

  private val syncedAt = MutableStateFlow<Instant?>(null)

  /**
   * When a sync of the signed-in account's library last finished, by [clock], even in an earlier
   * run of the app, or null if none has or while signed out.
   */
  val lastSynced: StateFlow<Instant?> = syncedAt.asStateFlow()

  private val syncRequests =
    MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

  private val uploads = MutableStateFlow<UploadAccess?>(null)

  /**
   * Whether the signed-in token may upload games to the server, or null while signed out or until
   * the server says. Each sync asks again, since the account's permissions can change.
   */
  val uploadAccess: StateFlow<UploadAccess?> = uploads.asStateFlow()

  init {
    scope.launch {
      state.collectLatest { account ->
        uploads.value = null
        syncedAt.value = null
        if (account is RommAccount) syncLibrary(account)
        else syncStatus.value = SyncStatus.NotStarted
      }
    }
  }

  /** Syncs the library with the server again, starting over if a sync is under way. */
  fun syncNow() {
    syncRequests.tryEmit(Unit)
  }

  private suspend fun syncLibrary(account: RommAccount) {
    val librarySync =
      LibrarySync(account.client, library, account.credentials.userId, clock = clock)
    syncedAt.value = librarySync.syncedAt()
    // A new request starts the sync over.
    syncRequests
      .onStart { emit(Unit) }
      .collectLatest {
        coroutineScope {
          launch { uploads.value = uploadAccess(account) }
          // A sync that fails tries again, sooner at first, as after the network drops for a
          // moment, then now and then, until it syncs, or a new request or sign-in starts over.
          var retries = 0
          while (true) {
            syncStatus.value =
              if (librarySync.isFirst()) SyncStatus.FirstSync else SyncStatus.Syncing
            syncStatus.value =
              try {
                librarySync.sync()
                syncedAt.value = librarySync.syncedAt()
                SyncStatus.Synced
              } catch (_: RommException.Unauthorized) {
                SyncStatus.Unauthorized
              } catch (e: RommException) {
                log.w(e) { "Library sync failed" }
                SyncStatus.Failed
              }
            if (syncStatus.value != SyncStatus.Failed) break
            delay(RetryDelays[minOf(retries++, RetryDelays.lastIndex)])
          }
        }
      }
  }
}

/**
 * What [account]'s token may upload. A device sign-in stores the scopes the server granted. When
 * those lack uploading, or a pasted token's scopes are unknown, the account's own scopes, which the
 * server reports, tell whether signing in again would help.
 */
private suspend fun uploadAccess(account: RommAccount): UploadAccess {
  val scopes = account.credentials.scopes
  if (UPLOAD_SCOPE in scopes) return UploadAccess.Allowed
  val accountScopes =
    try {
      account.client.me().oauthScopes
    } catch (e: RommException) {
      log.w(e) { "Couldn't read the account's scopes" }
      emptyList()
    }
  return when {
    accountScopes.isNotEmpty() && UPLOAD_SCOPE !in accountScopes -> UploadAccess.AccountMayNot
    scopes.isEmpty() -> UploadAccess.Unknown
    else -> UploadAccess.NotGranted
  }
}

/** How long a failed sync waits before each try again; the last repeats. */
private val RetryDelays = listOf(5.seconds, 15.seconds, 1.minutes, 5.minutes)

private val log = Logger.withTag("RommSession")
