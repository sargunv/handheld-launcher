package dev.sargunv.handheld.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.ui.design.CollectionTile
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.PlaceholderTile
import dev.sargunv.handheld.ui.design.PlatformTile
import dev.sargunv.handheld.ui.design.Tabs
import dev.sargunv.handheld.ui.design.TileGrid
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.places.AppState

/**
 * The tabs, with the player's showing: the grid of games from [source], or without one, the tab's
 * platforms or collections. L and R switch to the neighboring tab, stopping at the ends.
 */
@Composable
internal fun LibraryTabs(state: AppState, source: GridSource?, gridStates: SaveableStateHolder) {
  val tab = state.libraryView.tab
  fun switchTo(next: LibraryTab?) {
    if (next != null) state.libraryView.tab = next
  }
  Column(
    Modifier.fillMaxSize().onAction { action ->
      when (action) {
        Action.PreviousShelf -> switchTo(LibraryTab.entries.getOrNull(tab.ordinal - 1))
        Action.NextShelf -> switchTo(LibraryTab.entries.getOrNull(tab.ordinal + 1))
        else -> return@onAction false
      }
      true
    },
  ) {
    Tabs(
      LibraryTab.entries.map { it.title },
      selected = tab.ordinal,
      onSelect = { switchTo(LibraryTab.entries[it]) },
      tabModifier = { Modifier.testTag("library:tab:${LibraryTab.entries[it].name}") },
    )
    Box(Modifier.fillMaxWidth().weight(1f)) {
      // Each tab is a focus scope of its own, which takes focus as it shows.
      key(tab) {
        if (source != null) {
          GameGridPane(state, gridStates, source, title = tab.title, backHint = "Home")
        } else {
          ShelfList(state, tab)
        }
      }
    }
  }
}

/**
 * The platforms or collections of [tab], as tiles with their counts. Confirm opens the focused one,
 * and its menu offers Open with for its games.
 */
@Composable
private fun ShelfList(state: AppState, tab: LibraryTab) {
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
              summaries = summaries,
              focused = focused,
              onFocus = { view.focusShelf(tab, it.key) },
              onOpen = { view.open(tab, it.key, OpenedFrom.Tab) },
              onMenu = { menuFor = it },
            )
        }
      }
      HintBar(
        buildList {
          if (hasShelves) add(Hint(Action.Confirm, "Open"))
          add(Hint(Action.Back, "Home"))
          if (hasShelves) add(Hint(Action.Menu, "Menu"))
          add(Hint(Action.Search, "Search"))
        },
      )
    }
    menuFor?.let { ShelfMenu(state, it, onDismissRequest = { menuFor = null }) }
  }
}

@Composable
private fun ShelfTiles(
  summaries: List<ShelfSummary>,
  focused: LibraryShelf?,
  onFocus: (LibraryShelf) -> Unit,
  onOpen: (LibraryShelf) -> Unit,
  onMenu: (LibraryShelf) -> Unit,
) {
  // The list starts at the focused shelf, so its tile is there for focus to come back to.
  val grid =
    rememberLazyGridState(
      initialFirstVisibleItemIndex =
        summaries.indexOfFirst { it.shelf == focused }.coerceAtLeast(0),
    )
  TileGrid(Modifier.fillMaxSize().testTag("library:shelves"), state = grid) {
    items(summaries, key = { it.shelf.key }) { summary ->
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
          CollectionTile(
            shelfTileKey(shelf),
            shelf.title,
            modifier,
            facts = summary.facts,
            description = summary.description,
            onConfirm = { onOpen(shelf) },
            onAction = onAction,
          )
      }
    }
  }
}

/** Tiles of platforms or collections that aren't known yet, while the first sync runs. */
@Composable
private fun PlaceholderTiles(platforms: Boolean) {
  TileGrid(Modifier.fillMaxSize()) {
    items(PlaceholderCount) { PlaceholderTile(platform = platforms) }
  }
}

private const val PlaceholderCount = 8

private fun shelfTileKey(shelf: LibraryShelf) = "library:${shelf.key}"
