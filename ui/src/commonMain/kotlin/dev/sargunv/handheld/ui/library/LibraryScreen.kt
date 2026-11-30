package dev.sargunv.handheld.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.settings.GridView
import dev.sargunv.handheld.data.settings.LibraryFilter
import dev.sargunv.handheld.data.settings.LibraryGrid
import dev.sargunv.handheld.data.settings.LibrarySort
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Turning
import dev.sargunv.handheld.ui.game.AppCatalog
import dev.sargunv.handheld.ui.navigation.Navigator
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Description
import dev.sargunv.handheld.ui.places.FocusRest
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.descriptionOf
import dev.sargunv.handheld.ui.places.key
import dev.sargunv.handheld.ui.places.rested
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Where a shelf's games were opened from, which Back on them returns to. */
enum class OpenedFrom {
  Tab,
  Home,
}

/** Where a grid's games come from: a tab of games, or a shelf open over its tab. */
@Immutable
internal sealed interface GridSource {
  /** Names the source, so each one keeps its own focus. */
  val key: String

  /** Whether the grid has a filter. */
  val filters: Boolean

  /** The grid in the settings, which keeps the source's sort and filter. */
  val grid: LibraryGrid

  data class OfTab(val tab: LibraryTab) : GridSource {
    override val key = "tab:${tab.name}"

    // Every game on the On device tab is on the device, so it has nothing to filter.
    override val filters = tab != LibraryTab.OnDevice
    override val grid = LibraryGrid.OfTab(tab)
  }

  data class OfShelf(val shelf: LibraryShelf) : GridSource {
    override val key = shelf.key
    override val filters = true
    override val grid = shelf.grid
  }
}

/**
 * A grid's [games], the ones [filter] keeps in [sort]'s order, and how many are on the device by
 * [statuses]. [platforms] names each game's platform by its id.
 */
@Immutable
internal class GridGames(
  val games: List<LibraryGame>,
  val filter: LibraryFilter,
  val sort: LibrarySort,
  val statuses: Map<Long, RomStatus>,
  val platforms: Map<Long, String>,
) {
  val shown = games.shown(filter, sort, statuses)

  /** Each letter's first game in [shown], for the A–Z jump, which only the sort by name has. */
  val index: Map<Char, Int> = if (sort == LibrarySort.Name) jumpIndex(shown) else emptyMap()

  val onDevice = games.count { statusOf(it, statuses) is RomStatus.OnDevice }
}

/**
 * The Library's state holder, which its upper and lower screens share: the shelves of [tab], the
 * grid of games on it or on the shelf open over it, the focused item, and its description.
 *
 * It lives as long as the Places entry is on the back stack, which is the navigator's first and
 * never leaves it, in the store the [Navigator] keeps for that entry. So it keeps loading while
 * another place or a screen over the places shows, and the Library comes back as it was. Both
 * screens get it with [libraryModel], and [AppState] with [AppState.libraryView].
 *
 * The upper screen reads its state as snapshot state. The lower screen reads [description], a
 * [StateFlow] of the focused item's description once focus has rested on it for [FocusRest].
 */
@Stable
class LibraryModel
internal constructor(
  private val data: HandheldData,
  private val apps: AppCatalog,
  scope: CoroutineScope,
) : ViewModel(scope) {
  private var shownTab by mutableStateOf(data.settings.settings.value.library.tab)

  /** The tab that shows, which stays between launches. */
  var tab: LibraryTab
    get() = shownTab
    set(value) {
      shownTab = value
      data.settings.update { it.copy(library = it.library.copy(tab = value)) }
    }

  /** The key of the shelf focused on each tab, or open; a tab without one focuses its first. */
  private val shelfKeys = mutableStateMapOf<LibraryTab, String>()

  /** Where the shelf's games, open over its tab, were opened from, or null while the tab shows. */
  var openedFrom: OpenedFrom? by mutableStateOf(null)
    private set

  // The settings change from here and from elsewhere, so a change shows at once and still follows.
  private var settings by mutableStateOf(data.settings.settings.value.library)

  /** The sort and filter of [source]'s grid, which each grid keeps across launches. */
  internal fun viewOf(source: GridSource): GridView = settings.view(source.grid)

  /** Changes the sort and filter of [source]'s grid to [view]. */
  internal fun setView(source: GridSource, view: GridView) {
    settings = settings.withView(source.grid, view)
    data.settings.update { it.copy(library = it.library.withView(source.grid, view)) }
  }

  /** Letters to jump to, which the shown games' grid carries out. */
  internal val jumps = Channel<Char>(Channel.CONFLATED)

  /** Moves focus to the first shown game under [letter]. */
  fun jumpTo(letter: Char) {
    jumps.trySend(letter)
  }

  private var platforms: List<Platform>? by mutableStateOf(null)
  private var romPlatforms: Map<Long, Long>? by mutableStateOf(null)
  private var collectionRoms: Map<Pair<CollectionKind, Long>, Set<Long>>? by mutableStateOf(null)
  // The data layer's hot state, from its current values, so a new holder starts from them.
  private var statuses: Map<Long, RomStatus>? by mutableStateOf(data.statuses.value)
  private var local: List<LocalGame>? by mutableStateOf(null)
  private var platformSummaries: List<ShelfSummary>? by
    mutableStateOf(data.shelves.platforms.value?.let(::platformSummaries))
  private var collectionSummaries: List<ShelfSummary>? by
    mutableStateOf(data.shelves.collections.value?.let(::collectionSummaries))

  /** The ROMs of the last source to load. */
  private var loaded: LoadedRoms? by mutableStateOf(null)

  private val platformShelves by derivedStateOf { platformSummaries?.map { it.shelf } }
  private val collectionShelves by derivedStateOf { collectionSummaries?.map { it.shelf } }
  private val platformNames by derivedStateOf {
    platforms.orEmpty().associate { it.id to it.name }
  }

  /** The key of the shelf focused on [tab], or open, or null for its first. */
  fun shelfKey(tab: LibraryTab): String? = shelfKeys[tab]

  fun focusShelf(tab: LibraryTab, key: String) {
    shelfKeys[tab] = key
  }

  /** Opens the games of the shelf with [key] on [tab], over the tab. */
  fun open(tab: LibraryTab, key: String, from: OpenedFrom) {
    focusShelf(tab, key)
    openedFrom = from
  }

  /** Closes the open shelf, back to its tab. */
  fun close() {
    openedFrom = null
  }

  /** The shelves on [tab], or null while they load. Tabs of games have none. */
  internal fun shelves(tab: LibraryTab): List<LibraryShelf>? =
    when (tab) {
      LibraryTab.Platforms -> platformShelves
      LibraryTab.Collections -> collectionShelves
      LibraryTab.OnDevice,
      LibraryTab.AllGames -> emptyList()
    }

  /**
   * The shelves on [tab] with their counts of games, all and on this device, or null while they
   * load. Tabs of games have none.
   */
  internal fun summaries(tab: LibraryTab): List<ShelfSummary>? =
    when (tab) {
      LibraryTab.Platforms -> platformSummaries
      LibraryTab.Collections -> collectionSummaries
      LibraryTab.OnDevice,
      LibraryTab.AllGames -> emptyList()
    }

  /** The summary of the shelf focused on the tab that shows, or open over it. */
  internal val shelfSummary: ShelfSummary? by derivedStateOf {
    val shelf = shelf
    summaries(tab)?.find { it.shelf == shelf }
  }

  /** The platforms of [collection]'s games, or null while they load. */
  internal fun platformsOf(collection: Collection): List<Platform>? =
    collectionPlatforms(
      collection,
      platforms ?: return null,
      romPlatforms ?: return null,
      collectionRoms ?: return null,
    )

  /** The shelf focused on the tab that shows, or open over it. */
  internal val shelf: LibraryShelf? by derivedStateOf { shelves(tab)?.shelfAt(shelfKey(tab)) }

  /** Where the grid that shows gets its games, or null while a tab of shelves shows. */
  internal val source: GridSource? by derivedStateOf {
    when (val tab = tab) {
      LibraryTab.OnDevice,
      LibraryTab.AllGames -> GridSource.OfTab(tab)
      LibraryTab.Platforms,
      LibraryTab.Collections -> shelf?.takeIf { openedFrom != null }?.let(GridSource::OfShelf)
    }
  }

  /** The games of [source] under the sort and the filter, or null while they load. */
  internal val grid: GridGames? by derivedStateOf {
    val source = source ?: return@derivedStateOf null
    val roms = loaded?.takeIf { it.source == source.key }?.roms ?: return@derivedStateOf null
    val statuses = statuses ?: return@derivedStateOf null
    val local = local ?: return@derivedStateOf null
    val games =
      when (source) {
        // The local games are on the device, and in the whole library.
        is GridSource.OfTab ->
          (if (source.tab == LibraryTab.OnDevice) roms.onDevice(statuses) else roms) + local
        is GridSource.OfShelf ->
          when (val shelf = source.shelf) {
            // A platform's local games are in its grid too.
            is LibraryShelf.OfPlatform -> roms + local.filter { it.platformId == shelf.platform.id }
            is LibraryShelf.OfCollection -> roms
          }
      }
    val view = viewOf(source)
    GridGames(
      games,
      if (source.filters) view.filter else LibraryFilter.All,
      view.sort,
      statuses,
      platformNames,
    )
  }

  /** The key of the game that last had focus in a grid, which stays while a dialog has focus. */
  private var focusedGame: GameKey? by mutableStateOf(null)

  /** Notes that the game [key] has focus. */
  internal fun focusGame(key: GameKey) {
    focusedGame = key
  }

  /**
   * What has focus, as the lower screen describes it: the focused game while a grid shows it, or on
   * a tab of platforms or collections the focused one, or inside one, that one until a game has
   * focus.
   */
  internal val focused: Focused? by derivedStateOf {
    val game = focusedGame?.let { key -> grid?.shown?.find { it.key == key } }
    val shelf = shelfSummary?.shelf?.takeIf { source == null || openedFrom != null }
    when {
      source != null && game != null -> Focused.OnGame(game)
      shelf is LibraryShelf.OfPlatform -> Focused.OnPlatform(shelf.platform)
      shelf is LibraryShelf.OfCollection -> Focused.OnCollection(shelf.collection)
      else -> null
    }
  }

  /** The description of what has [focused], once focus has rested on it. */
  @OptIn(ExperimentalCoroutinesApi::class)
  internal val description: StateFlow<Description> = snapshotFlow {
    focused
  }
    .rested(keyOf = { it?.key })
    .flatMapLatest { data.descriptionOf(it, apps) }
    .stateIn(viewModelScope, SharingStarted.Eagerly, Description.None)

  init {
    viewModelScope.launch { load() }
  }

  /** Keeps what Library shows up to date with [data]. It runs until cancelled. */
  private suspend fun load() = coroutineScope {
    val cache = data.library
    launch { data.settings.settings.collect { settings = it.library } }
    launch { cache.platforms().collect { platforms = it } }
    launch {
      data.shelves.platforms.filterNotNull().collect { platformSummaries = platformSummaries(it) }
    }
    launch {
      data.shelves.collections.filterNotNull().collect {
        collectionSummaries = collectionSummaries(it)
      }
    }
    launch { cache.romPlatforms().collect { romPlatforms = it } }
    launch { cache.collectionRoms().collect { collectionRoms = it } }
    launch { data.statuses.filterNotNull().collect { statuses = it } }
    launch { data.games.localGames().collect { local = it } }
    snapshotFlow { source }
      .distinctUntilChangedBy { it?.key }
      .collectLatest { source ->
        if (source != null) romsOf(source).collect { loaded = LoadedRoms(source.key, it) }
      }
  }

  companion object {
    /** Makes the [state]'s Library holder. */
    internal fun factory(state: AppState) = viewModelFactory {
      initializer { LibraryModel(state.data, state.platform.apps, state.holderScope()) }
    }
  }

  private fun romsOf(source: GridSource): Flow<List<Rom>> {
    val cache = data.library
    return when (source) {
      is GridSource.OfTab -> cache.allRoms()
      is GridSource.OfShelf ->
        when (val shelf = source.shelf) {
          is LibraryShelf.OfPlatform -> cache.romsOnPlatform(shelf.platform.id)
          is LibraryShelf.OfCollection ->
            cache.romsInCollection(shelf.collection.kind, shelf.collection.id)
        }
    }
  }
}

/** The Library's holder, from the current entry's store, as [AppState.libraryView] gets it. */
@Composable
internal fun libraryModel(state: AppState): LibraryModel =
  viewModel(factory = remember(state) { LibraryModel.factory(state) })

/** The [roms] of the grid source with the key [source]. */
private class LoadedRoms(val source: String, val roms: List<Rom>)

/**
 * Library: four tabs, which L and R switch between. On device and All games are grids of games.
 * Platforms and Collections are grids of shelves, each of which opens as a grid of its games, where
 * L and R step to the neighboring shelves and Back returns to the tab.
 */
@Composable
internal fun LibraryPlace(state: AppState) {
  val view = libraryModel(state)
  // Each grid of games, sort and filter keeps its own focus and scroll position.
  val gridStates = rememberSaveableStateHolder()
  // A shelf's games open from its tile, and Back returns to it.
  val source = view.source
  Turning(
    source,
    order = { if (it is GridSource.OfShelf) 1 else 0 },
    key = { it is GridSource.OfShelf },
    into = true,
  ) {
    if (source is GridSource.OfShelf) {
      ShelfGames(state, source, gridStates)
    } else {
      LibraryTabs(state, source, gridStates)
    }
  }
}
