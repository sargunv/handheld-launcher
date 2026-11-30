package dev.sargunv.handheld.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.ui.design.CollectionStack
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.PlaceholderCover
import dev.sargunv.handheld.ui.design.PlaceholderTile
import dev.sargunv.handheld.ui.design.PlatformTile
import dev.sargunv.handheld.ui.design.ShelfFill
import dev.sargunv.handheld.ui.design.ShelfGrid
import dev.sargunv.handheld.ui.design.Tabs
import dev.sargunv.handheld.ui.design.Turning
import dev.sargunv.handheld.ui.design.rememberShelfGridState
import dev.sargunv.handheld.ui.design.stackWidth
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.SyncHintBar
import dev.sargunv.handheld.ui.places.rememberStackCovers
import dev.sargunv.handheld.ui.places.shelfFacts

/**
 * The tabs, with the player's showing: the grid of games from [source], or without one, the tab's
 * platforms or collections. L and R switch to the neighboring tab, stopping at the ends. The tabs
 * themselves show on the places' plate, as [LibraryHeader].
 */
@Composable
internal fun LibraryTabs(state: AppState, source: GridSource?, gridStates: SaveableStateHolder) {
  val tab = state.libraryView.tab
  fun switchTo(next: LibraryTab?) {
    if (next != null) state.libraryView.tab = next
  }
  // Each tab is a focus scope of its own, which takes focus as it shows.
  Turning(
    tab,
    order = { it.ordinal },
    Modifier.fillMaxSize().onAction { action ->
      when (action) {
        Action.PreviousShelf -> switchTo(LibraryTab.entries.getOrNull(tab.ordinal - 1))
        Action.NextShelf -> switchTo(LibraryTab.entries.getOrNull(tab.ordinal + 1))
        else -> return@onAction false
      }
      true
    },
  ) {
    val facts = tabFacts(state.libraryView, tab)
    if (source != null) {
      GameGridPane(state, gridStates, source, title = tab.title, backHint = "Home", facts = facts)
    } else {
      ShelfList(state, tab, facts)
    }
  }
}

/**
 * The Library's row on the places' plate, under the places: its tabs, or inside a platform or a
 * collection, the shelves of its tab, with the open one in the middle. L and R switch them.
 */
@Composable
internal fun LibraryHeader(state: AppState) {
  val view = state.libraryView
  val tab = view.tab
  val source = view.source
  if (source is GridSource.OfShelf) {
    val shelves = view.shelves(tab).orEmpty().ifEmpty { listOf(source.shelf) }
    val at = shelves.indexOf(source.shelf).coerceAtLeast(0)
    // A strip of its own, which starts with the open shelf in the middle.
    key(GridSource.OfShelf::class) {
      Tabs(
        shelves.map { it.title },
        selected = at,
        onSelect = { view.focusShelf(tab, shelves[it].key) },
        tabModifier = {
          if (it == at) Modifier.testTag("shelf:${shelves[it].key}").semantics { heading() }
          else Modifier
        },
      )
    }
  } else {
    Tabs(
      LibraryTab.entries.map { it.title },
      selected = tab.ordinal,
      onSelect = { view.tab = LibraryTab.entries[it] },
      tabModifier = { Modifier.testTag("library:tab:${LibraryTab.entries[it].name}") },
    )
  }
}

/**
 * The platforms or collections of [tab], as tiles with their counts. Confirm opens the focused one,
 * and its menu offers Open with for its games.
 */
@Composable
private fun ShelfList(state: AppState, tab: LibraryTab, facts: String?) {
  val view = state.libraryView
  val sync by state.data.romm.sync.collectAsState()
  val summaries = view.summaries(tab)
  val focused = view.shelf
  var menuFor by remember { mutableStateOf<LibraryShelf?>(null) }
  val hasShelves = !summaries.isNullOrEmpty()
  // A new scope each time the tab shows, so focus lands on the shelf that was open, even when L
  // and R moved on from the one that opened.
  FocusScope(Modifier.fillMaxSize(), initialFocus = focused?.let(::shelfTileKey)) {
    Column(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxWidth().weight(1f)) {
        when {
          summaries == null -> Unit
          summaries.isEmpty() && sync.beforeFirstSync ->
            PlaceholderTiles(platforms = tab == LibraryTab.Platforms)
          summaries.isEmpty() ->
            if (tab == LibraryTab.Collections) {
              EmptyState("No collections", detail = "Collections come from your RomM server")
            } else {
              EmptyState("No platforms", detail = "Games come from your RomM server")
            }
          else ->
            ShelfTiles(
              state = state,
              summaries = summaries,
              focused = focused,
              onFocus = { view.focusShelf(tab, it.key) },
              onOpen = { view.open(tab, it.key, OpenedFrom.Tab) },
              onMenu = { menuFor = it },
            )
        }
      }
      SyncHintBar(
        state,
        buildList {
          if (hasShelves) add(Hint(Action.Confirm, "Open"))
          add(Hint(Action.Back, "Home"))
          if (hasShelves) add(Hint(Action.Menu, "Menu"))
          add(Hint(Action.Search, "Search"))
        },
        facts = facts,
      )
    }
    menuFor?.let { ShelfMenu(state, it, onDismissRequest = { menuFor = null }) }
  }
}

/**
 * The [summaries]' shelves, standing on shelves of their own: a platform's tile, or a collection's
 * stack of covers, which one tab or the other holds.
 */
@Composable
private fun ShelfTiles(
  state: AppState,
  summaries: List<ShelfSummary>,
  focused: LibraryShelf?,
  onFocus: (LibraryShelf) -> Unit,
  onOpen: (LibraryShelf) -> Unit,
  onMenu: (LibraryShelf) -> Unit,
) {
  val metrics = Design.metrics
  // The grid opens at the focused shelf, so its tile is there for focus to come back to.
  val grid =
    rememberShelfGridState(
      initialItem = summaries.indexOfFirst { it.shelf == focused }.coerceAtLeast(0),
    )
  val platforms = summaries.firstOrNull()?.shelf is LibraryShelf.OfPlatform
  ShelfGrid(
    summaries,
    key = { it.shelf.key },
    width = { if (platforms) metrics.tileWidth else stackWidth(metrics.gridCoverHeight) },
    standing = if (platforms) metrics.platformTileHeight else metrics.gridCoverHeight,
    modifier = Modifier.fillMaxSize().testTag("library:shelves"),
    fill = if (platforms) ShelfFill.Items else ShelfFill.Gaps,
    labels = !platforms,
    state = grid,
  ) { summary ->
    val shelf = summary.shelf
    val modifier = Modifier.onFocusChanged { if (it.isFocused) onFocus(shelf) }
    val onAction = { action: Action ->
      if (action == Action.Menu) onMenu(shelf)
      action == Action.Menu
    }
    when (shelf) {
      is LibraryShelf.OfPlatform ->
        PlatformTile(
          shelfTileKey(shelf),
          shelf.title,
          shelf.platform.slug,
          modifier,
          facts = summary.facts,
          art = shelf.platform.artUrl,
          description = summary.description,
          onConfirm = { onOpen(shelf) },
          onAction = onAction,
        )
      is LibraryShelf.OfCollection ->
        CollectionStack(
          shelfTileKey(shelf),
          shelf.title,
          rememberStackCovers(state.data, shelf.collection),
          metrics.gridCoverHeight,
          modifier,
          facts = summary.facts,
          description = summary.description,
          onConfirm = { onOpen(shelf) },
          onAction = onAction,
        )
    }
  }
}

/** Tiles of platforms or collections that aren't known yet, while the first sync runs. */
@Composable
private fun PlaceholderTiles(platforms: Boolean) {
  val metrics = Design.metrics
  val height = if (platforms) metrics.platformTileHeight else metrics.gridCoverHeight
  ShelfGrid(
    List(PlaceholderCount) { it },
    key = { "placeholder:$it" },
    width = { if (platforms) metrics.tileWidth else stackWidth(metrics.gridCoverHeight) },
    standing = height,
    modifier = Modifier.fillMaxSize(),
    fill = if (platforms) ShelfFill.Items else ShelfFill.Gaps,
    labels = !platforms,
  ) {
    if (platforms) PlaceholderTile() else PlaceholderCover(height)
  }
}

private const val PlaceholderCount = 8

private fun shelfTileKey(shelf: LibraryShelf) = "library:${shelf.key}"

/** What the hints' plate says of [tab]: how many games it holds, or how many shelves. */
private fun tabFacts(view: LibraryModel, tab: LibraryTab): String? =
  when (tab) {
    LibraryTab.OnDevice,
    LibraryTab.AllGames -> view.grid?.let { shelfFacts(it.games.size, it.onDevice) }
    LibraryTab.Platforms ->
      view.summaries(tab)?.size?.let { if (it == 1) "1 platform" else "$it platforms" }
    LibraryTab.Collections ->
      view.summaries(tab)?.size?.let { if (it == 1) "1 collection" else "$it collections" }
  }
