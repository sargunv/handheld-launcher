package dev.sargunv.handheld.ui.game

import dev.sargunv.handheld.data.Adopter
import dev.sargunv.handheld.data.saves.EarlierSave
import dev.sargunv.handheld.data.saves.SaveCopy
import dev.sargunv.handheld.data.saves.StillRunningChoice
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.launch.CollectionId
import dev.sargunv.handheld.domain.launch.LaunchRules
import dev.sargunv.handheld.ui.saves.RestoreOutcome
import dev.sargunv.handheld.ui.saves.SaveConflict
import dev.sargunv.handheld.ui.saves.StillRunning
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Plays games. Each platform supplies its own, since starting another app is platform-specific. */
interface GameLauncher {
  /**
   * Whether this device lets the launcher close emulators that are running in the background, which
   * the player can turn on with [play]'s `closeEmulators`.
   */
  val canCloseEmulators: Boolean
    get() = false

  /** The game whose launch or game is under way, or null. One is under way at a time. */
  val playing: StateFlow<GameKey?>
    get() = NothingPlaying

  /**
   * Plays [game], whose file or folder is at [path], in the app [rules] pick for it, and returns
   * once the player is back from the game, with what they should know about how it went, in plain
   * words. [collections] are the collections [game] is in. A ROM's save syncs with RomM; a local
   * game's stays on the device, since RomM files saves by ROM.
   *
   * [game] is in [playing], and in [Adopter.unfinished] until its play is over, from before this
   * first suspends. While another game's launch or game is under way, or [game]'s last play isn't
   * over, it doesn't play, and says so.
   *
   * @param onProgress hears what the launch is doing before the game starts, such as downloading
   *   the game's core, in a few words.
   * @param closeEmulators whether the player turned on closing emulators: the launcher checks
   *   whether an emulator is running, and offers to close it.
   * @param askStillRunning asks what to do when RomM has a newer save, but the emulator may still
   *   hold the game in memory.
   * @param chooseSave asks which copy of the game's save to keep when both changed since they last
   *   synced. Null cancels the launch and leaves both copies as they are.
   */
  suspend fun play(
    game: LibraryGame,
    path: String,
    rules: LaunchRules,
    collections: Set<CollectionId>,
    onProgress: (String) -> Unit,
    closeEmulators: Boolean,
    askStillRunning: suspend (StillRunning) -> StillRunningChoice,
    chooseSave: suspend (SaveConflict) -> SaveCopy?,
  ): List<String>

  /**
   * Makes [version] [game]'s current save, in the save of the app [rules] pick for the game, whose
   * file or folder is at [path], with save sync's
   * [restore][dev.sargunv.handheld.data.saves.SaveSync.restore]. [collections] are the collections
   * [game] is in.
   *
   * Like [play], [game] is in [Adopter.unfinished] from before this first suspends until it
   * returns, so neither a play of it nor the adopt step starts meanwhile. While a launch or game is
   * under way, or [game]'s last play isn't over, it changes nothing, and says so.
   */
  suspend fun restoreSave(
    game: LibraryGame,
    path: String,
    rules: LaunchRules,
    collections: Set<CollectionId>,
    version: EarlierSave,
  ): RestoreOutcome

  /** A launcher for platforms that can't play games yet. */
  object Unsupported : GameLauncher {
    override suspend fun play(
      game: LibraryGame,
      path: String,
      rules: LaunchRules,
      collections: Set<CollectionId>,
      onProgress: (String) -> Unit,
      closeEmulators: Boolean,
      askStillRunning: suspend (StillRunning) -> StillRunningChoice,
      chooseSave: suspend (SaveConflict) -> SaveCopy?,
    ): List<String> = listOf("Can't play on this device")

    override suspend fun restoreSave(
      game: LibraryGame,
      path: String,
      rules: LaunchRules,
      collections: Set<CollectionId>,
      version: EarlierSave,
    ): RestoreOutcome = RestoreOutcome.Failed("Can't restore on this device")
  }
}

private val NothingPlaying: StateFlow<GameKey?> = MutableStateFlow(null).asStateFlow()
