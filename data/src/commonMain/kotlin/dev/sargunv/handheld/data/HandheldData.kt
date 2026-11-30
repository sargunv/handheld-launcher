package dev.sargunv.handheld.data

import dev.sargunv.handheld.data.auth.RommCredentials
import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.data.downloads.DeviceGames
import dev.sargunv.handheld.data.downloads.DownloadManager
import dev.sargunv.handheld.data.downloads.LocalGameState
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.downloads.UploadManager
import dev.sargunv.handheld.data.library.CoverAspects
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.library.GameRecords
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
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.saves.BuiltInSaves
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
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
 * @param cacheDir where save sync stages the saves it downloads, and the manuals read and the
 *   covers' shapes are kept.
 * @param settingsFile where the settings are kept.
 * @param storage lists the mounted storage targets, the device's own first.
 * @param canWrite whether the app may write to the storage targets now.
 * @param engine the HTTP engine of the app's one [http] client.
 * @param clock tells the time: when each sync finishes, and how long ago that was.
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
  val clock: Clock = Clock.System,
) {
  /** The app's one HTTP client, which everything that goes online shares. */
  val http = httpClient(engine)

  val settings = SettingsStore(settingsFile, scope)

  val games = DeviceGames(library, storage, scope, File(dataDir, "local-content.json"))

  val romm =
    RommSession(
      SecretStore(credentials),
      library,
      File(dataDir, "save-sync"),
      scope,
      http,
      clock,
    )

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

  /** The shape of each cover's art, as it was when it last loaded. */
  val coverAspects = CoverAspects(File(cacheDir, "cover-aspects.json"), scope)

  /** Finds games by title, offline. */
  val search = LibrarySearch(library, games.localGames())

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

  // What the screens share, kept hot: each is read once in [scope] and kept up to date for as long
  // as it runs, so a screen that shows later starts from its current value, not from a query, and
  // a focused item is described from memory. Each is null until it's first been read.

  /**
   * The library's games that are on the device or in the queue, by ROM id, as
   * [DownloadManager.statuses] says. A game missing here is only on the server.
   */
  val statuses: StateFlow<Map<Long, RomStatus>?> =
    downloads.statuses().stateIn(scope, SharingStarted.Eagerly, null)

  /** Each platform's name by its id, as the library last synced them. */
  val platformNames: StateFlow<Map<Long, String>?> =
    library
      .platforms()
      .map { platforms -> platforms.associate { it.id to it.name } }
      .distinctUntilChanged()
      .stateIn(scope, SharingStarted.Eagerly, null)

  /** The platforms and collections with games, with their counts. */
  val shelves = LibraryShelves(library, statuses.filterNotNull(), games.localGames(), scope)

  /** The player's record with every game, which a game's description looks its own up in. */
  @OptIn(ExperimentalCoroutinesApi::class)
  val records: StateFlow<GameRecords?> =
    combine(
        library.lastPlayed(),
        plays.lastPlayed,
        saveSync.flatMapLatest { it?.statuses() ?: flowOf(emptyMap()) },
        ::GameRecords,
      )
      .distinctUntilChanged()
      .stateIn(scope, SharingStarted.Eagerly, null)

  /**
   * The [RECENT_GAMES] games played most recently, on this device or as the server last said of any
   * device, the latest first, local games included.
   */
  val recentlyPlayed: StateFlow<List<LibraryGame>?> =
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
        ordered.mapNotNull { roms[it] ?: localByKey[it] }.take(RECENT_GAMES)
      }
      .distinctUntilChanged()
      .stateIn(scope, SharingStarted.Eagerly, null)

  /**
   * Every game played on this device, server games and local ones, in no order: plays the server
   * may not have heard of, which a platform's or a collection's own recent plays add to the
   * server's.
   */
  val playedHere: StateFlow<List<LibraryGame>?> =
    combine(plays.lastPlayed, games.localGames().onStart { emit(emptyList()) }) { device, local ->
        val localByKey = local.associateBy { it.key }
        library.roms(device.keys.mapNotNull { (it as? GameKey.Romm)?.romId }) +
          device.keys.mapNotNull { localByKey[it] }
      }
      .distinctUntilChanged()
      .stateIn(scope, SharingStarted.Eagerly, null)

  /** The [RECENT_GAMES] games the server added most recently, the latest first. */
  val recentlyAdded: StateFlow<List<Rom>?> =
    library.recentlyAdded(RECENT_GAMES).stateIn(scope, SharingStarted.Eagerly, null)

  /** The player's record with [game]: when it was last played, and its saves' state. */
  fun record(game: GameKey): Flow<GameRecord> =
    records.filterNotNull().map { it[game] }.distinctUntilChanged()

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

  companion object {
    /** How many games [recentlyPlayed] and [recentlyAdded] hold, which is a shelf's worth. */
    const val RECENT_GAMES = 20
  }
}
