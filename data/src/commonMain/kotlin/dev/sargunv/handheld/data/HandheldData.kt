package dev.sargunv.handheld.data

import dev.sargunv.handheld.data.auth.RommCredentials
import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.data.downloads.DeviceGames
import dev.sargunv.handheld.data.downloads.DownloadManager
import dev.sargunv.handheld.data.downloads.LocalGameState
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.downloads.UploadManager
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.library.LibrarySearch
import dev.sargunv.handheld.data.library.LibraryShelves
import dev.sargunv.handheld.data.library.PlayLog
import dev.sargunv.handheld.data.library.latest
import dev.sargunv.handheld.data.manuals.Manuals
import dev.sargunv.handheld.data.romm.RommAccount
import dev.sargunv.handheld.data.romm.RommSession
import dev.sargunv.handheld.data.romm.RommState
import dev.sargunv.handheld.data.saves.BuiltInSaveFolders
import dev.sargunv.handheld.data.saves.SaveSync
import dev.sargunv.handheld.data.settings.SettingsStore
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.PerGameState
import dev.sargunv.handheld.domain.saves.BuiltInSaves
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The settings, the games on the device, the sign-in to RomM, the download queue, uploads and save
 * sync, for as long as [scope] runs.
 *
 * @param credentials where the RomM sign-in is kept.
 * @param dataDir where the download queue, the content scan's cache, the play log, save sync's
 *   records and the built-in session's saves go.
 * @param cacheDir where save sync stages the saves it downloads, and the manuals read are kept.
 * @param settingsFile where the settings are kept.
 * @param storage lists the mounted storage targets, the device's own first.
 * @param canWrite whether the app may write to the storage targets now.
 * @param engine the HTTP engine of the app's one [http] client.
 */
class HandheldData(
  credentials: Vault<RommCredentials>,
  val library: LibraryCache,
  dataDir: File,
  cacheDir: File,
  settingsFile: File,
  storage: () -> List<StorageTarget>,
  private val scope: CoroutineScope,
  canWrite: Flow<Boolean> = flowOf(true),
  engine: HttpClientEngine = OkHttp.create(),
) {
  /** The app's one HTTP client, which everything that goes online shares. */
  val http = httpClient(engine)

  val settings = SettingsStore(settingsFile, scope)

  val games = DeviceGames(library, storage, scope, File(dataDir, "local-content.json"))

  val romm = RommSession(SecretStore(credentials), library, File(dataDir, "save-sync"), scope, http)

  val downloads =
    DownloadManager(
      queueFile = File(dataDir, "downloads.json"),
      library = library,
      games = games,
      romm = romm.state,
      storage = storage,
      scope = scope,
      canWrite = canWrite,
      storageSettings = { settings.settings.value.storage },
    )

  val uploads = UploadManager(romm, scope)

  /** The games' manuals, kept once read. */
  val manuals = Manuals(File(cacheDir, "manuals"), romm)

  /** When each game was last played on this device. */
  val plays = PlayLog(File(dataDir, "plays.json"), scope)

  /** Finds games by title, offline. */
  val search = LibrarySearch(library, games.localGames())

  /** The platforms and collections with games, with their counts. */
  val shelves = LibraryShelves(library, downloads.statuses(), games.localGames())

  /**
   * The games played most recently, on this device or as the server last said of any device, the
   * latest first, local games included.
   */
  fun recentlyPlayed(limit: Int): Flow<List<LibraryGame>> =
    combine(
        library.lastPlayed(),
        plays.lastPlayed,
        games.localGames().onStart { emit(emptyList()) },
      ) { server, device, local ->
        val times = server.mapKeysTo(mutableMapOf<GameKey, Instant>()) { GameKey.Romm(it.key) }
        for ((key, at) in device) times[key] = latest(times[key], at)!!
        val localByKey = local.associateBy { it.key }
        val ordered = times.entries.sortedByDescending { it.value }.map { it.key }
        val roms =
          library.roms(ordered.mapNotNull { (it as? GameKey.Romm)?.romId }).associateBy { it.key }
        ordered.mapNotNull { roms[it] ?: localByKey[it] }.take(limit)
      }
      .distinctUntilChanged()

  /** The player's record with [game]: when it was last played, and its saves' state. */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun record(game: GameKey): Flow<GameRecord> =
    when (game) {
      is GameKey.Romm ->
        combine(
          library.lastPlayed(game.romId),
          plays.lastPlayed(game),
          saveSync.flatMapLatest { it?.statuses(game.romId) ?: flowOf(emptyList()) },
        ) { server, device, saves ->
          GameRecord(latest(server, device), saves, savesSync = true)
        }
      is GameKey.Local ->
        plays.lastPlayed(game).map { GameRecord(it, emptyList(), savesSync = false) }
    }.distinctUntilChanged()

  /**
   * Signs out of the server, and stops an upload that's sending. Unless [keepQueue], the downloads
   * not yet done leave the queue, and the server hears of each install it asked for that was
   * canceled.
   */
  fun signOut(keepQueue: Boolean) {
    val account = romm.account
    uploads.stop()
    if (!keepQueue && account != null) downloads.dropQueue(account)
    scope.launch { romm.signIn.signOut() }
  }

  /**
   * The game [key] names: a ROM from the library, or a local game once the scan of the platforms'
   * folders has found it. Null when there's no such game, such as a file that's gone or now matches
   * a ROM.
   */
  suspend fun game(key: GameKey): LibraryGame? =
    when (key) {
      is GameKey.Romm -> library.rom(key.romId)
      is GameKey.Local ->
        (games.localGame(key.path).first { it != null } as? LocalGameState.Local)?.game
    }

  /**
   * The signed-in account's save sync, or null while signed out. There's one for each account, so
   * its syncs run one at a time.
   */
  val saveSync: StateFlow<SaveSync?> =
    romm.state
      .map { account ->
        (account as? RommAccount)?.let {
          SaveSync(
            it.client,
            it.saveRecords,
            it.saveHistory,
            File(cacheDir, "save-staging"),
            deviceId = it.credentials.deviceId,
          )
        }
      }
      .stateIn(scope, SharingStarted.Eagerly, null)

  /** The built-in session's save folders, with the signed-in account's save history. */
  val builtInSaveFolders =
    BuiltInSaveFolders(BuiltInSaves(File(dataDir, "saves").path)) {
      (romm.state.first { it != RommState.Unknown } as? RommAccount)?.saveHistory
    }

  /** What's kept per game, the settings and the built-in saves, handed to each file's ROM. */
  val adopter =
    Adopter(
      games.adoptions,
      PerGameState.of(
        PerGameState {
          settings.update { s -> s.adopted(it) }
          emptyList()
        },
        builtInSaveFolders,
        plays,
      ),
      scope,
    )
}
