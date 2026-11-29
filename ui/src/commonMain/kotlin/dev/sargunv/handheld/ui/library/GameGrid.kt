package dev.sargunv.handheld.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.romm.SyncStatus
import dev.sargunv.handheld.data.settings.LibraryFilter
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.design.CoverGrid
import dev.sargunv.handheld.ui.design.CoverMark
import dev.sargunv.handheld.ui.design.CoverTile
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.NeighborHeader
import dev.sargunv.handheld.ui.design.PlaceholderCover
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.focus.LocalFocusScope
import dev.sargunv.handheld.ui.game.GameItemMenu
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.navigation.BackHandler
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.NOT_ON_SERVER
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.describes
import dev.sargunv.handheld.ui.places.where
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * The games of [source]'s shelf, open from its tab, under its name between its neighbors'. L and R
 * step between shelves, stopping at the ends, and Back returns to the tab, or Home when Home opened
 * it. A platform's games take its tone.
 */
@Composable
internal fun ShelfGames(
  state: AppState,
  source: GridSource.OfShelf,
  gridStates: SaveableStateHolder,
) {
  val view = state.libraryView
  val tab = view.tab
  val shelves = view.shelves(tab).orEmpty()
  val shelf = source.shelf
  val at = shelves.indexOf(shelf)

  fun moveTo(next: LibraryShelf?) {
    if (next != null) view.focusShelf(tab, next.key)
  }

  fun close() {
    if (view.openedFrom == OpenedFrom.Home) {
      // Leaving the Library closes the shelf too.
      state.showPlace(Place.Home)
    } else {
      view.close()
    }
  }

  PlatformTone((shelf as? LibraryShelf.OfPlatform)?.platform?.slug)
  BackHandler(
    onBack = ::close,
    Modifier.fillMaxSize().onAction { action ->
      when (action) {
        // At either end, L and R stay on the shelf rather than leave it for another tab.
        Action.PreviousShelf -> moveTo(shelves.step(shelf.key, -1))
        Action.NextShelf -> moveTo(shelves.step(shelf.key, 1))
        else -> return@onAction false
      }
      true
    },
  ) {
    GameGridPane(
      state = state,
      gridStates = gridStates,
      source = source,
      title = shelf.title,
      backHint = if (view.openedFrom == OpenedFrom.Home) "Home" else "Back",
    ) {
      NeighborHeader(
        previous = shelves.getOrNull(at - 1)?.title,
        title = shelf.title,
        next = shelves.getOrNull(at + 1)?.title,
        status = view.shelfSummary?.facts,
        titleModifier = Modifier.testTag("shelf:${shelf.key}"),
      )
    }
  }
}

/**
 * The grid of games from [source], under [header]. Select opens its options: the sort, the filter
 * when the source has one, the A–Z jump, and a shelf's Open with. X opens the focused game's menu.
 * Each source keeps its own focus for each sort and filter. Before the first sync it shows
 * placeholders, and without games it says what's missing.
 */
@Composable
internal fun GameGridPane(
  state: AppState,
  gridStates: SaveableStateHolder,
  source: GridSource,
  title: String,
  backHint: String,
  header: @Composable () -> Unit = {},
) {
  val view = state.libraryView
  val grid = view.grid
  val sync by state.data.romm.sync.collectAsState()
  var optionsOpen by remember { mutableStateOf(false) }
  var menuFor by remember { mutableStateOf<LibraryGame?>(null) }
  // The options sort and filter, which a grid with no games at all has no use for.
  val hasOptions = !grid?.games.isNullOrEmpty()
  // The game the hints are for: the focused one, while the grid shows it.
  val focusedGame =
    (state.focused as? Focused.OnGame)?.game?.takeIf { grid?.shown?.contains(it) == true }

  Box(
    Modifier.fillMaxSize().onAction { action ->
      if (action == Action.Options && hasOptions) optionsOpen = true
      action == Action.Options && hasOptions
    },
  ) {
    Column(Modifier.fillMaxSize()) {
      header()
      Box(Modifier.fillMaxWidth().weight(1f)) {
        val shownView = view.viewOf(source)
        val filter = if (source.filters) shownView.filter else LibraryFilter.All
        val stateKey = "${source.key}/${shownView.sort}/$filter"
        gridStates.SaveableStateProvider(stateKey) {
          key(stateKey) {
            FocusScope(Modifier.fillMaxSize()) {
              when {
                grid == null -> Unit
                grid.games.isEmpty() && sync.beforeFirstSync && source.fromServer ->
                  PlaceholderGrid()
                grid.games.isEmpty() -> EmptyGames(source)
                grid.shown.isEmpty() -> EmptyState(noMatches(grid.filter))
                else -> GameGrid(state, grid, onMenu = { menuFor = it })
              }
            }
          }
        }
      }
      HintBar(
        buildList {
          if (focusedGame != null) add(Hint(Action.Confirm, "Open"))
          add(Hint(Action.Back, backHint))
          if (focusedGame != null) add(Hint(Action.Menu, "Menu"))
          if (hasOptions) add(Hint(Action.Options, "Options"))
          add(Hint(Action.Search, "Search"))
        },
      )
    }
    if (optionsOpen) {
      GridOptions(state, source, title, onDismissRequest = { optionsOpen = false })
    }
    menuFor?.let { game -> GameItemMenu(state, game, onDismissRequest = { menuFor = null }) }
  }
}

/** Whether the server's games are still to come in the first sync. */
internal val SyncStatus.beforeFirstSync: Boolean
  get() = this == SyncStatus.NotStarted || this == SyncStatus.FirstSync

/** Whether the source's games come from the server, so the first sync fills it. */
private val GridSource.fromServer: Boolean
  get() = this !is GridSource.OfTab || tab != LibraryTab.OnDevice

/** What a grid with no games at all says: what's missing, and where to get it. */
@Composable
private fun EmptyGames(source: GridSource) {
  if (source.fromServer) {
    EmptyState("No games", detail = "Games come from your RomM server")
  } else {
    EmptyState("No games on this device", detail = "Games download from their page")
  }
}

/** What a filter that leaves none of the games says. */
private fun noMatches(filter: LibraryFilter): String =
  when (filter) {
    LibraryFilter.OnDevice -> "None on this device"
    LibraryFilter.NotOnDevice -> "All on this device"
    LibraryFilter.All -> "No games"
  }

/** A grid of covers that aren't known yet, while the first sync runs. */
@Composable
private fun PlaceholderGrid() {
  val height = Design.metrics.gridCoverHeight
  CoverGrid(Modifier.fillMaxSize()) {
    items(PlaceholderCount) { PlaceholderCover(height) }
  }
}

private const val PlaceholderCount = 18

@Composable
private fun GameGrid(state: AppState, games: GridGames, onMenu: (LibraryGame) -> Unit) {
  val view = state.libraryView
  val grid = rememberLazyGridState()
  val scope = LocalFocusScope.current
  val currentGames by rememberUpdatedState(games)
  LaunchedEffect(view, scope) {
    view.jumps.receiveAsFlow().collectLatest { letter ->
      val current = currentGames
      val target = current.index[letter] ?: return@collectLatest
      grid.scrollToItem(target)
      scope?.focus(gameTag(current.shown[target]))
    }
  }
  val height = Design.metrics.gridCoverHeight
  CoverGrid(Modifier.fillMaxSize().testTag("library:grid"), state = grid) {
    items(games.shown, key = { gameTag(it) }) { game ->
      val status = statusOf(game, games.statuses)
      CoverTile(
        key = gameTag(game),
        art = coverArt(game, games.platforms[game.platformId]),
        height = height,
        modifier = Modifier.describes(state, Focused.OnGame(game)),
        facts = gameFacts(game, games.platforms[game.platformId]),
        mark = coverMark(game, status),
        description =
          when (game) {
            is Rom -> game.title
            is LocalGame -> "${game.title}, ${NOT_ON_SERVER.lowercase()}"
          },
        stateDescription = status.where,
        onConfirm = { state.navigator.push(Screen.Game(game.key, game.title)) },
        onAction = { action ->
          if (action == Action.Menu) onMenu(game)
          action == Action.Menu
        },
        // Tools find the games on the device by these, as the project's notes say.
        coverModifier =
          if (status is RomStatus.OnDevice) Modifier.testTag(onDeviceTag(game)) else Modifier,
      )
    }
  }
}

/** The tag of [game]'s cover while it's on the device. */
private fun onDeviceTag(game: LibraryGame): String =
  when (game) {
    is Rom -> "onDevice:${game.id}"
    is LocalGame -> "onDevice:local:${game.path}"
  }

/** [game]'s cover: its box art, or for a local game, one made from its file's name. */
private fun coverArt(game: LibraryGame, platform: String?): CoverArt =
  CoverArt(
    game.title,
    game.platformSlug,
    platform ?: game.platformSlug.value,
    (game as? Rom)?.coverSmallUrl,
  )

/** The facts under the focused cover: its platform, and a ROM's year and first genre. */
private fun gameFacts(game: LibraryGame, platform: String?): String {
  val name = platform ?: game.platformSlug.value
  val facts =
    when (game) {
      // An ISO instant starts with its year.
      is Rom ->
        listOfNotNull(name, game.releaseDate?.toString()?.take(4), game.genres.firstOrNull())
      is LocalGame -> listOf(name)
    }
  return facts.joinToString(" · ")
}

/** The mark of [game]'s state on its cover, or null for a game of the server not on the device. */
private fun coverMark(game: LibraryGame, status: RomStatus): CoverMark? =
  when {
    game is LocalGame -> CoverMark.NotOnServer
    status is RomStatus.OnDevice -> CoverMark.OnDevice
    status == RomStatus.Queued -> CoverMark.Queued
    status is RomStatus.Downloading -> CoverMark.Downloading(status.progress)
    status is RomStatus.Failed -> CoverMark.Failed
    else -> null
  }
