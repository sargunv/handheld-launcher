package dev.sargunv.handheld.data.saves

import dev.sargunv.handheld.data.romm.RommSave
import java.io.File
import kotlin.time.Instant

/** An earlier version of a game's save, which [SaveSync.restore] can make the current one. */
sealed interface EarlierSave {
  /** When it was saved. */
  val savedAt: Instant

  /** The device it came from, or null when not known. */
  val from: SaveOrigin?

  /** The app it belongs to, as [saveApp] names it, or null when not known. */
  val app: String?

  /** A save on the server, from the device [from]. */
  data class OnRomm(val save: RommSave, override val from: SaveOrigin?) : EarlierSave {
    override val savedAt: Instant
      get() = save.updatedAt

    override val app: String?
      get() = saveApp(save.emulator)
  }

  /** A save kept in the history on this device, which the server doesn't hold. */
  data class Kept(val kept: KeptSave) : EarlierSave {
    override val savedAt: Instant
      get() = kept.savedAt

    override val from: SaveOrigin?
      get() = kept.from

    override val app: String
      get() = kept.emulator
  }
}

/**
 * A game's save history, as [SaveSync.history] lists it.
 *
 * @param saves the earlier versions, newest first.
 * @param current each emulator's newest save in the server's slot, which is its current save.
 * @param rommError why the server's saves aren't listed, or null when they are.
 */
data class SaveHistory(
  val saves: List<EarlierSave>,
  val current: List<EarlierSave.OnRomm>,
  val rommError: String?,
) {
  /** The apps the game has saves of, on the server or in the history, as [saveApp] names them. */
  val apps: Set<String>
    get() = (current + saves).mapNotNullTo(mutableSetOf()) { it.app }
}

/** What [SaveSync.restore] did. */
sealed interface RestoreResult {
  /**
   * The version is the save at [file] now, and the device's save it replaced, if there was one, is
   * kept in the history at [previous]. It went to the server as [save], or when that failed for
   * [uploadError], goes at the next sync.
   */
  data class Restored(
    val file: File,
    val previous: File?,
    val save: RommSave?,
    val uploadError: String? = null,
  ) : RestoreResult

  /** The version is another app's save, not this one's. Nothing changed. */
  data object OtherApp : RestoreResult

  /**
   * The version is a file the history keeps that isn't a save, such as a save state. Nothing
   * changed.
   */
  data object NotASave : RestoreResult

  /** There's no save on the device, and none of [folders] can take one. Nothing changed. */
  data class NoFolder(val folders: List<String>) : RestoreResult
}
