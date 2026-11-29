package dev.sargunv.handheld.data.saves

import kotlin.time.Instant

/** One of the two copies of a game's save: the one on this device, or the one on the server. */
enum class SaveCopy {
  Device,
  Server,
}

/**
 * A copy of a game's save that save sync kept in the game's history, on this device, before another
 * copy replaced it.
 *
 * @param copy where the kept copy came from.
 * @param emulator what kept the save on this device, as its history folder names it: the emulator,
 *   or [BUILT_IN_APP] for the built-in session's saves under every core.
 * @param name the save's own file name, as it was when kept.
 * @param savedAt when the copy was saved, as far as the history knows: when it last changed on the
 *   device, or reached the server, else when it was kept.
 * @param from the device the copy came from, or null when the history doesn't know.
 * @param isSave whether the copy is the game's save, as the save it replaced was, so a restore can
 *   put it back. The history also keeps other files, such as the save states and core files of a
 *   local game whose ROM had saves already, which aren't.
 */
data class KeptSave(
  val path: String,
  val keptAt: Instant,
  val copy: SaveCopy,
  val emulator: String,
  val sizeBytes: Long,
  val name: String,
  val savedAt: Instant,
  val from: SaveOrigin?,
  val isSave: Boolean,
)
