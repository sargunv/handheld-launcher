package dev.sargunv.handheld.ui.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.achievements.RommAchievements
import dev.sargunv.handheld.data.achievements.achievements
import dev.sargunv.handheld.data.downloads.LocalGameState
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.data.saves.SaveHistory
import dev.sargunv.handheld.data.saves.SaveStatus
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.library.statusOf
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.gameInMemory
import dev.sargunv.handheld.ui.places.platformName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform

/** What the Game page knows of its game. */
internal sealed interface ShownGame {
  /** The game is being read. */
  data object Loading : ShownGame

  data class Found(val game: LibraryGame) : ShownGame

  /** The library has no such ROM. */
  data object Missing : ShownGame

  /** A local game whose file is gone. */
  data object Gone : ShownGame
}

/** Something only RomM can say, which it says once asked: [Pending] until it [Read]s. */
@Immutable
internal sealed interface Remote<out T> {
  data object Pending : Remote<Nothing>

  data class Read<T>(val value: T) : Remote<T>
}

/** RomM's [value], or null while it's [Remote.Pending]. */
internal val <T> Remote<T>.read: T?
  get() = (this as? Remote.Read)?.value

/**
 * Where [rom]'s saves stand: [statuses], their records on this device, and [history], what RomM and
 * the history hold, or null while signed out.
 */
@Immutable internal data class GameSaves(val statuses: List<SaveStatus>, val history: SaveHistory?)

/**
 * Everything the Game page's two screens show of its game: the game, its platform's name, where it
 * is ([status]), the player's [record] with it, and what RomM says of its [saves] and
 * [achievements], with the [collections] it's in. Each part not read yet is null or pending.
 */
@Immutable
internal data class GameState(
  val shown: ShownGame,
  val platform: String,
  val status: RomStatus?,
  val record: GameRecord?,
  val saves: Remote<GameSaves> = Remote.Pending,
  val achievements: Remote<RommAchievements?> = Remote.Pending,
  val collections: List<String>? = null,
) {
  val game: LibraryGame?
    get() = (shown as? ShownGame.Found)?.game
}

/**
 * The Game page's state holder, in the store of its back stack entry, so both screens read the same
 * [state] and a screen over the page, such as its manual, finds it as it was on the way back.
 *
 * The game comes from memory when a screen had it, such as the item that opened the page, so the
 * page is whole from its first frame; [ready] says when it is. RomM's word on the saves and the
 * achievements comes once it answers, and loads again as the saves change, keeping what it said
 * last meanwhile.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class GameModel(
  private val data: HandheldData,
  val key: GameKey,
  inMemory: LibraryGame?,
  scope: CoroutineScope,
) : ViewModel(scope) {
  private val initial: ShownGame = inMemory?.let(ShownGame::Found) ?: ShownGame.Loading

  private val shown: StateFlow<ShownGame> =
    when (key) {
      is GameKey.Romm ->
        flow {
          emit(data.library.rom(key.romId)?.let(ShownGame::Found) ?: ShownGame.Missing)
        }
      // A local game that a scan matches to a ROM shows as it was until the ROM's page takes its
      // place.
      is GameKey.Local ->
        data.games.localGame(key.path).transform {
          when (it) {
            is LocalGameState.Local -> emit(ShownGame.Found(it.game))
            LocalGameState.Gone -> emit(ShownGame.Gone)
            is LocalGameState.Matched,
            null -> Unit
          }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, initial)

  private val rom: Flow<Rom?> =
    shown.map { (it as? ShownGame.Found)?.game as? Rom }.distinctUntilChanged()

  private val saves: Flow<Remote<GameSaves>> =
    rom
      .flatMapLatest<Rom?, Remote<GameSaves>> { rom ->
        if (rom == null) return@flatMapLatest flowOf(Remote.Read(GameSaves(emptyList(), null)))
        // A play may sync them, so they load again as one starts and once it's over.
        val playing = data.adopter.unfinished.map { rom.key in it }.distinctUntilChanged()
        combine(data.saveSync, playing, data.record(rom.key)) { sync, _, record -> sync to record }
          .mapLatest { (sync, record) ->
            Remote.Read(GameSaves(record.saves, sync?.history(rom.id)))
          }
      }
      .onStart { emit(Remote.Pending) }

  private val achievements: Flow<Remote<RommAchievements?>> =
    rom
      .flatMapLatest<Rom?, Remote<RommAchievements?>> { rom ->
        flow { emit(Remote.Read(rom?.let { loadAchievements(data, it.id) })) }
      }
      .onStart { emit(Remote.Pending) }

  private val collections: Flow<List<String>?> =
    rom
      .flatMapLatest<Rom?, List<String>?> { rom ->
        flow { emit(rom?.let { data.library.collectionsOf(it.id).map { c -> c.name } }.orEmpty()) }
      }
      .onStart { emit(null) }

  private val local =
    combine(shown, data.platformNames, data.statuses, data.records) {
      shown,
      names,
      statuses,
      records ->
      localState(shown, names, statuses, records?.get(key))
    }

  /** What the page shows of its game. */
  val state: StateFlow<GameState> =
    combine(local, saves, achievements, collections) { local, saves, achievements, collections ->
        local.copy(saves = saves, achievements = achievements, collections = collections)
      }
      .stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        localState(
          initial,
          data.platformNames.value,
          data.statuses.value,
          data.records.value?.get(key),
        ),
      )

  /** Whether the game is known, so its page can show whole, but for what RomM says. */
  val ready: StateFlow<Boolean> =
    state
      .map { it.shown != ShownGame.Loading }
      .stateIn(viewModelScope, SharingStarted.Eagerly, initial != ShownGame.Loading)

  private fun localState(
    shown: ShownGame,
    names: Map<Long, String>?,
    statuses: Map<Long, RomStatus>?,
    record: GameRecord?,
  ): GameState {
    val game = (shown as? ShownGame.Found)?.game
    return GameState(
      shown,
      game?.let { platformName(it, names.orEmpty()) }.orEmpty(),
      game
        ?.takeIf { statuses != null || it is LocalGame }
        ?.let { statusOf(it, statuses.orEmpty()) },
      record,
    )
  }

  companion object {
    /** Makes the holder of the Game page of [key], from what [state]'s screens have in memory. */
    fun factory(state: AppState, key: GameKey) = viewModelFactory {
      initializer { GameModel(state.data, key, state.gameInMemory(key), state.holderScope()) }
    }
  }
}

/** The holder of the Game page of [key], from the current entry's store. */
@Composable
internal fun gameModel(state: AppState, key: GameKey): GameModel =
  viewModel(factory = remember(state, key) { GameModel.factory(state, key) })

/**
 * The game's achievements from RomM, or null when there are none to show or RomM is out of reach.
 * It only reads.
 */
internal suspend fun loadAchievements(data: HandheldData, romId: Long): RommAchievements? =
  try {
    data.romm.account?.client?.achievements(romId)
  } catch (e: RommException) {
    log.w(e) { "Reading the achievements of ROM $romId failed" }
    null
  }

private val log = Logger.withTag("GameModel")
