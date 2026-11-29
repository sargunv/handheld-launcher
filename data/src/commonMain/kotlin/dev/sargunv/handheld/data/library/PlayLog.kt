package dev.sargunv.handheld.data.library

import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.JsonFile
import dev.sargunv.handheld.domain.Adoption
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.PerGameState
import java.io.File
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * When each game was last played on this device, kept in [file], including local games and plays
 * the server hasn't heard of. A change shows at once and goes to the file after, as the settings
 * do. It's per-game state, so a local game's last play goes to its ROM, unless the ROM's is later.
 */
class PlayLog(file: File, scope: CoroutineScope, private val clock: Clock = Clock.System) :
  PerGameState {
  private val stored = JsonFile(file, Plays.serializer())
  private val current =
    MutableStateFlow(
      stored.read()?.lastPlayed.orEmpty().mapValues { Instant.fromEpochMilliseconds(it.value) },
    )

  /** When each game was last played on this device. */
  val lastPlayed: StateFlow<Map<GameKey, Instant>> = current.asStateFlow()

  /** When [game] was last played on this device, or null when it hasn't been. */
  fun lastPlayed(game: GameKey): Flow<Instant?> = current.map { it[game] }.distinctUntilChanged()

  /** Notes that [game] is being played now. */
  fun record(game: GameKey) {
    val now = clock.now()
    current.update { it + (game to now) }
  }

  override suspend fun adopt(adoptions: List<Adoption>): List<Adoption> {
    current.update { plays ->
      val moved = plays.toMutableMap()
      for ((local, rom) in adoptions) {
        val played = moved.remove(local) ?: continue
        moved[rom] = maxOf(played, moved[rom] ?: played)
      }
      moved
    }
    return emptyList()
  }

  init {
    // Undispatched, so it's following the plays before any change.
    scope.launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
      current.drop(1).collect {
        try {
          stored.write(Plays(it.mapValues { (_, at) -> at.toEpochMilliseconds() }))
        } catch (e: IOException) {
          Logger.withTag("PlayLog").w(e) { "Couldn't write $file" }
        }
      }
    }
  }

  /** The file's contents: when each game was last played, in milliseconds since the epoch. */
  @Serializable private data class Plays(val lastPlayed: Map<GameKey, Long> = emptyMap())
}
