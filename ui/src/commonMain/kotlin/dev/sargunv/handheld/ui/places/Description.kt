package dev.sargunv.handheld.ui.places

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.library.CollectionShelf
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.library.GameRecords
import dev.sargunv.handheld.data.library.PlatformShelf
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.game.AppCatalog
import dev.sargunv.handheld.ui.game.OpenWithScope
import dev.sargunv.handheld.ui.game.chainFor
import dev.sargunv.handheld.ui.game.opensIn
import dev.sargunv.handheld.ui.library.statusOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/**
 * What the lower screen says about the item focused on the upper one. It's immutable, and made from
 * what's already in memory: the item itself, and the data layer's hot state, so describing an item
 * needs no query of its own, and a description is always all of one item. The parts that haven't
 * been read yet at all, as just after the app starts, are null, and the lower screen holds their
 * place at their loaded size.
 *
 * A screen's holder makes it for its focused item, and both screens read it from there.
 */
@Immutable
sealed interface Description {
  /** Nothing to describe: nothing has focus, or what has focus has no description. */
  data object None : Description

  /** A [game] on its [platform], with where it is ([status]) and the player's [record] with it. */
  data class OfGame(
    val game: LibraryGame,
    val platform: String,
    val status: RomStatus?,
    val record: GameRecord?,
  ) : Description

  /**
   * A [platform] with its counts ([shelf]), its newest [covers], the covers of the games on it
   * [played] most recently, and the app its games open in ([opensIn]), or null when no app on the
   * device opens them.
   */
  data class OfPlatform(
    val platform: Platform,
    val shelf: PlatformShelf?,
    val covers: List<CoverArt>,
    val played: List<CoverArt> = emptyList(),
    val opensIn: String? = null,
  ) : Description

  /**
   * A [collection] with its counts and platforms ([shelf]), its newest [covers], and the game in it
   * the player [lastPlayed], or null when they've played none.
   */
  data class OfCollection(
    val collection: Collection,
    val shelf: CollectionShelf?,
    val covers: List<CoverArt>,
    val lastPlayed: PlayedGame? = null,
  ) : Description
}

/** A [game] and when it was last played ([at]). */
@Immutable data class PlayedGame(val game: LibraryGame, val at: Instant)

/**
 * How long focus rests on an item before the lower screen describes it, so holding a direction
 * moves across the upper screen without churning the lower one.
 */
internal val FocusRest: Duration = 120.milliseconds

/**
 * This flow's items once each has rested for [rest]: an item that focus moves on from sooner is
 * never emitted. The first item, one after nothing, and a return to the item last emitted aren't
 * held back, since nothing would churn. Items are told apart by [keyOf], so a newer value of the
 * same item, such as after a sync, goes through at once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<T>.rested(rest: Duration = FocusRest, keyOf: (T) -> Any? = { it }): Flow<T> =
  flow {
    var shown: Any? = null
    var first = true
    emitAll(
      transformLatest { item ->
        val key = keyOf(item)
        if (!first && shown != null && key != null && key != shown) delay(rest)
        first = false
        shown = key
        emit(item)
      },
    )
  }

/** How many covers a platform's strip or a collection's mosaic draws from. */
private const val DESCRIPTION_COVERS = 18

/** How many of a platform's games played most recently its description shows. */
private const val PLAYED_COVERS = 8

/**
 * [focused]'s description, kept up to date with the data layer's hot state. A game's comes from
 * memory at once. A platform's or a collection's covers and recent plays are read for it, and a
 * platform's asks [apps] which apps are installed, for the one its games open in; its first
 * description waits for them, so it shows whole.
 */
internal fun HandheldData.descriptionOf(
  focused: Focused?,
  apps: AppCatalog = AppCatalog.None,
): Flow<Description> {
  val description: Flow<Description> =
    when (focused) {
      is Focused.OnGame ->
        combine(platformNames, statuses, records) { names, statuses, records ->
          describeGame(focused.game, names, statuses, records)
        }
      is Focused.OnPlatform -> {
        val platform = focused.platform
        val covers =
          library.recentlyAddedOnPlatform(platform.id, DESCRIPTION_COVERS).map { roms ->
            roms.map { coverArt(it, platform.name) }
          }
        // The server's plays, and every play on this device, which it may not have heard of.
        val played =
          combine(
            library.recentlyPlayedOnPlatform(platform.id, PLAYED_COVERS),
            playedHere,
            records,
          ) { server, here, records ->
            latestPlayed(server + here.orEmpty().filter { it.platformId == platform.id }, records)
              .take(PLAYED_COVERS)
              .map { coverArt(it.game, platform.name) }
          }
        val scope = OpenWithScope.Platform(platform.slug)
        val opensIn =
          combine(flow { emit(apps.apps()) }, settings.settings) { apps, settings ->
            opensIn(chainFor(scope, platform.slug, emptySet(), settings.launch, apps), apps)
          }
        combine(shelves.platforms, covers, played, opensIn) { shelves, covers, played, opensIn ->
          Description.OfPlatform(
            platform,
            shelves?.find { it.platform.id == platform.id },
            covers,
            played,
            opensIn,
          )
        }
      }
      is Focused.OnCollection -> {
        val collection = focused.collection
        val roms =
          library.recentlyAddedInCollection(collection.kind, collection.id, DESCRIPTION_COVERS)
        val members =
          library.collectionRoms().map { it[collection.kind to collection.id].orEmpty() }
        val lastPlayed =
          combine(
            library.recentlyPlayedInCollection(collection.kind, collection.id, 1),
            playedHere,
            members,
            records,
          ) { server, here, members, records ->
            val playedHere = here.orEmpty().filter { it is Rom && it.id in members }
            latestPlayed(server + playedHere, records).firstOrNull()
          }
        combine(shelves.collections, platformNames, roms, lastPlayed) {
          shelves,
          names,
          roms,
          lastPlayed ->
          Description.OfCollection(
            collection,
            shelves?.find {
              it.collection.kind == collection.kind && it.collection.id == collection.id
            },
            roms.map { coverArt(it, platformName(it, names.orEmpty())) },
            lastPlayed,
          )
        }
      }
      is Focused.OnComponent,
      null -> flow { emit(Description.None) }
    }
  return description.distinctUntilChanged()
}

/** [games] that have been played, each once, by when they were last played as [records] say. */
private fun latestPlayed(games: List<LibraryGame>, records: GameRecords?): List<PlayedGame> =
  games
    .distinctBy { it.key }
    .mapNotNull { game -> records?.get(game.key)?.lastPlayed?.let { PlayedGame(game, it) } }
    .sortedByDescending { it.at }

/**
 * [game]'s description from the platforms' [names], the [statuses] and the [records], each null
 * while it hasn't been read. A local game is always on the device.
 */
internal fun describeGame(
  game: LibraryGame,
  names: Map<Long, String>?,
  statuses: Map<Long, RomStatus>?,
  records: GameRecords?,
): Description.OfGame =
  Description.OfGame(
    game,
    platformName(game, names.orEmpty()),
    if (statuses != null || game is LocalGame) statusOf(game, statuses.orEmpty()) else null,
    records?.get(game.key),
  )

/**
 * [game]'s description, for a screen without a holder of its own yet. It reads the data layer's hot
 * state, so it's whole on its first frame.
 */
@Composable
internal fun rememberGameDescription(state: AppState, game: LibraryGame): Description.OfGame {
  val data = state.data
  val names by data.platformNames.collectAsStateWithLifecycle()
  val statuses by data.statuses.collectAsStateWithLifecycle()
  val records by data.records.collectAsStateWithLifecycle()
  return remember(game, names, statuses, records) { describeGame(game, names, statuses, records) }
}
