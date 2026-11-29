package dev.sargunv.handheld.data.library

import dev.sargunv.handheld.data.saves.SaveStatus
import kotlin.time.Instant

/**
 * The player's record with a game, as Home, the Game page and the lower screen during play show it.
 */
data class GameRecord(
  /**
   * When the game was last played: on this device, or on any device as the server last said, which
   * ever is later. Null when it never was.
   */
  val lastPlayed: Instant?,
  /** Where each of the game's saves on this device stands with the server, the latest first. */
  val saves: List<SaveStatus>,
  /**
   * Whether the game's saves sync with the server. A local game's don't, since the server files
   * saves by its own games, so they stay on the device until the game is on the server.
   */
  val savesSync: Boolean,
)

/** The later of two times, either of which may be missing. */
internal fun latest(a: Instant?, b: Instant?): Instant? =
  if (a == null) b else if (b == null) a else maxOf(a, b)
