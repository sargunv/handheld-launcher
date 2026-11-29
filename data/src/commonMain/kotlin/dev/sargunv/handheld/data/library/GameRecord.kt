package dev.sargunv.handheld.data.library

import dev.sargunv.handheld.data.saves.SaveStatus
import dev.sargunv.handheld.domain.GameKey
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

/**
 * The player's record with every game, from what's in memory: when the server last said each ROM
 * was played ([server]), when each game was last played on this device ([device]), and each ROM's
 * save statuses ([saves]). Looking a game up starts no query, so a screen can describe any game the
 * moment it has focus.
 */
data class GameRecords(
  private val server: Map<Long, Instant>,
  private val device: Map<GameKey, Instant>,
  private val saves: Map<Long, List<SaveStatus>>,
) {
  /** The player's record with [game]. */
  operator fun get(game: GameKey): GameRecord =
    when (game) {
      is GameKey.Romm ->
        GameRecord(
          latest(server[game.romId], device[game]),
          saves[game.romId].orEmpty(),
          savesSync = true,
        )
      is GameKey.Local -> GameRecord(device[game], emptyList(), savesSync = false)
    }
}
