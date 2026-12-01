package dev.sargunv.handheld.ui.library

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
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
import dev.sargunv.handheld.ui.design.PlaceholderCover
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.TabPages
import dev.sargunv.handheld.ui.design.rememberShelfGridState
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
import dev.sargunv.handheld.ui.places.SyncHintBar
import dev.sargunv.handheld.ui.places.gameFacts
import dev.sargunv.handheld.ui.places.where
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * The games of the [open] shelf, opened from its tab or Home, under the strip of its tab's shelves
 * that [ShelfTabs] shows, with each shelf's games on a page of its own. L and R step between
 * shelves, stopping at the ends, as do a swipe across and a drag of the strip, and Back returns to
 * the tab, or Home when Home opened it. A platform's games take its tone.
 */
@Composable
internal fun ShelfPages(state: AppState, open: OpenShelves, gridStates: SaveableStateHolder) {
  val view = state.libraryView
  val tab = open.tab
  val shelves = open.shelves
  val shelf = shelves[open.at]

  fun moveTo(next: LibraryShelf?) {
    if (next != null) view.focusShelf(tab, next.key)
  }

  fun close() {
    if (view.openedFrom == OpenedFrom.Home) state.showPlace(Place.Home) else view.close()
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
    TabPages(open.tabs, Modifier.fillMaxSize(), key = { shelves[it].key }) { index ->
      val page = shelves[index]
      GameGridPane(
        state = state,
        gridStates = gridStates,
        source = GridSource.OfShelf(page),
        title = page.title,
        backHint = if (view.openedFrom == OpenedFrom.Home) "Home" else "Back",
        facts = view.summaries(tab)?.find { it.shelf == page }?.facts,
      )
    }
  }
}

/**
 * The grid of games from [source], with [facts] about them on the hints' plate. Select opens its
 * options: the sort, the filter when the source has one, the A–Z jump, and a shelf's Open with. X
 * opens the focused game's menu. Each source keeps its own focus for each sort and filter. Before
 * the first sync it shows placeholders, and without games it says what's missing.
 */
@Composable
internal fun GameGridPane(
  state: AppState,
  gridStates: SaveableStateHolder,
  source: GridSource,
  title: String,
  backHint: String,
  facts: String?,
) {
  val view = state.libraryView
  DisposableEffect(view, source) { onDispose(view.want(source)) }
  val grid = view.gridOf(source)
  val sync by state.data.romm.sync.collectAsState()
  var optionsOpen by remember { mutableStateOf(false) }
  var menuFor by remember { mutableStateOf<LibraryGame?>(null) }
  // The options sort and filter, which a grid with no games at all has no use for.
  val hasOptions = !grid?.games.isNullOrEmpty()
  // The game the hints are for: the focused one, while the grid shows it.
  val focusedGame = (view.focused as? Focused.OnGame)?.game

  Box(
    Modifier.fillMaxSize().onAction { action ->
      if (action == Action.Options && hasOptions) optionsOpen = true
      action == Action.Options && hasOptions
    },
  ) {
    Column(Modifier.fillMaxSize()) {
      val shownView = view.viewOf(source)
      val filter = if (source.filters) shownView.filter else LibraryFilter.All
      val stateKey = "${source.key}/${shownView.sort}/$filter"
      // A new sort or filter shows at once.
      key(stateKey) {
        gridStates.SaveableStateProvider(stateKey) {
          FocusScope(Modifier.fillMaxWidth().weight(1f)) {
            when {
              grid == null -> Unit
              grid.games.isEmpty() && sync.beforeFirstSync && source.fromServer -> PlaceholderGrid()
              grid.games.isEmpty() -> EmptyGames(source)
              grid.shown.isEmpty() -> EmptyState(noMatches(grid.filter))
              else -> GameGrid(state, grid, source.isPlatform, onMenu = { menuFor = it })
            }
          }
        }
      }
      SyncHintBar(
        state,
        buildList {
          if (focusedGame != null) add(Hint(Action.Confirm, "Open"))
          add(Hint(Action.Back, backHint))
          if (focusedGame != null) add(Hint(Action.Menu, "Menu"))
          if (hasOptions) add(Hint(Action.Options, "Options"))
          add(Hint(Action.Search, "Search"))
        },
        facts = facts,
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

/** Whether the source's games are one platform's, whose covers are one shape. */
private val GridSource.isPlatform: Boolean
  get() = this is GridSource.OfShelf && shelf is LibraryShelf.OfPlatform

/** A grid of covers that aren't known yet, while the first sync runs. */
@Composable
private fun PlaceholderGrid() {
  val height = Design.metrics.gridCoverHeight
  CoverGrid(
    List(PlaceholderCount) { it },
    key = { "placeholder:$it" },
    art = { CoverArt("", null, "") },
    height = height,
    modifier = Modifier.fillMaxSize(),
  ) { _, _ ->
    PlaceholderCover(height)
  }
}

private const val PlaceholderCount = 18

/**
 * The covers of [games], each on its row's shelf. One [platform]'s covers are one shape, so they're
 * larger, and their rows fill the width. Until the player acts in it, the grid stays at its start,
 * with focus on its first game, as its games come in.
 */
@Composable
private fun GameGrid(
  state: AppState,
  games: GridGames,
  platform: Boolean,
  onMenu: (LibraryGame) -> Unit,
) {
  val view = state.libraryView
  val grid = rememberShelfGridState()
  val scope = LocalFocusScope.current
  val currentGames by rememberUpdatedState(games)
  // Whether the player has acted in the grid: see below.
  var acted by rememberSaveable { mutableStateOf(false) }
  // The game the grid itself last put focus on. Focus moving to another is the player's.
  var placed by remember { mutableStateOf<String?>(null) }
  // Only the grid that shows takes the jumps, not one sliding past.
  LaunchedEffect(view, scope, scope?.isActive) {
    if (scope?.isActive == false) return@LaunchedEffect
    view.jumps.receiveAsFlow().collectLatest { letter ->
      val current = currentGames
      val target = current.index[letter] ?: return@collectLatest
      acted = true
      grid.scrollToItem(target)
      scope?.focus(gameTag(current.shown[target]))
    }
  }
  // The device's games and the server's arrive apart, so before they settle the grid can show some
  // of them, such as only the local games. Focus that landed on the first of those would stay
  // there, and the grid would scroll to keep it in view, so where the grid starts would depend on
  // which arrived first. Any action on a cover, a tap, a jump, focus moving off the game the grid
  // put
  // it on, or a drag of the grid is the player's and ends this.
  val first = gameTag(games.shown.first())
  LaunchedEffect(first, acted, scope?.isActive) {
    if (acted || scope?.isActive != true) return@LaunchedEffect
    placed = first
    grid.scrollToItem(0)
    scope.focus(first)
  }
  LaunchedEffect(grid) {
    grid.list.interactionSource.interactions.collect {
      if (it is DragInteraction.Start) acted = true
    }
  }
  val metrics = Design.metrics
  val height = if (platform) metrics.shelfCoverHeight else metrics.gridCoverHeight
  CoverGrid(
    games.shown,
    key = ::gameTag,
    art = { coverArt(it, games.platforms[it.platformId]) },
    height = height,
    modifier = Modifier.fillMaxSize().testTag("library:grid"),
    fill = platform,
    state = grid,
  ) { game, aspect ->
    val status = statusOf(game, games.statuses)
    CoverTile(
      key = gameTag(game),
      art = coverArt(game, games.platforms[game.platformId]),
      height = height,
      modifier =
        Modifier.onFocusChanged {
          if (!it.isFocused) return@onFocusChanged
          view.focusGame(game.key)
          if (placed.let { placed -> placed != null && placed != gameTag(game) }) acted = true
        },
      facts = gameFacts(game, games.platforms[game.platformId] ?: game.platformSlug.value),
      mark = coverMark(game, status),
      description =
        when (game) {
          is Rom -> game.title
          is LocalGame -> "${game.title}, ${NOT_ON_SERVER.lowercase()}"
        },
      stateDescription = status.where,
      onConfirm = {
        acted = true
        state.navigator.push(Screen.Game(game.key, game.title))
      },
      onAction = { action ->
        acted = true
        if (action == Action.Menu) onMenu(game)
        action == Action.Menu
      },
      // Tools find the games on the device by these, as the project's notes say.
      coverModifier =
        if (status is RomStatus.OnDevice) Modifier.testTag(onDeviceTag(game)) else Modifier,
      aspect = aspect,
    )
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
    (game as? Rom)?.coverUrl,
  )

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
