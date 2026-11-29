package dev.sargunv.handheld.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.library.CollectionShelf
import dev.sargunv.handheld.data.library.PlatformShelf
import dev.sargunv.handheld.data.romm.SyncStatus
import dev.sargunv.handheld.data.settings.HomeSettings
import dev.sargunv.handheld.data.settings.HomeShelf
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.ButtonKind
import dev.sargunv.handheld.ui.design.CollectionTile
import dev.sargunv.handheld.ui.design.CoverTile
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.PlaceholderCover
import dev.sargunv.handheld.ui.design.PlaceholderTile
import dev.sargunv.handheld.ui.design.PlatformTile
import dev.sargunv.handheld.ui.design.Shelf
import dev.sargunv.handheld.ui.design.ShelfRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.ToggleRow
import dev.sargunv.handheld.ui.focus.FocusLazyColumn
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.focus.LocalFocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.library.LibraryShelf
import dev.sargunv.handheld.ui.library.OpenedFrom
import dev.sargunv.handheld.ui.library.statusOf
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Focused
import dev.sargunv.handheld.ui.places.ItemMenu
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.coverArt
import dev.sargunv.handheld.ui.places.coverDescription
import dev.sargunv.handheld.ui.places.coverMark
import dev.sargunv.handheld.ui.places.describes
import dev.sargunv.handheld.ui.places.gameCount
import dev.sargunv.handheld.ui.places.gameFacts
import dev.sargunv.handheld.ui.places.label
import dev.sargunv.handheld.ui.places.onDeviceCount
import dev.sargunv.handheld.ui.places.platformName
import dev.sargunv.handheld.ui.places.rememberPlatformNames
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** How many games a shelf of games holds. */
private const val SHELF_SIZE = 20

/** How long Home waits for play history to land before it settles on what has focus. */
private val HERO_GRACE = 2.seconds

/** What Home shows: the shelves' contents, as the library cache last had them. */
private class HomeShelves(
  val played: List<LibraryGame>,
  val platforms: List<PlatformShelf>,
  val collections: List<CollectionShelf>,
  val added: List<LibraryGame>,
) {
  fun isEmpty(shelf: HomeShelf) =
    when (shelf) {
      HomeShelf.RecentlyPlayed -> played.isEmpty()
      HomeShelf.Platforms -> platforms.isEmpty()
      HomeShelf.Collections -> collections.isEmpty()
      HomeShelf.RecentlyAdded -> added.isEmpty()
    }

  val hasGames: Boolean
    get() = HomeShelf.entries.any { !isEmpty(it) }
}

/**
 * Home: the shelves in the order the player set, Recently played first by default, its first game
 * larger and focused as Home opens. A plays a game on the device, and opens the page of one that
 * isn't; on a platform or a collection it opens its games as the Library does. X opens the focused
 * item's menu, and Select Home's options, which turn each shelf on or off and reorder them.
 *
 * Before the first sync, the shelves show placeholders. A sync that lands later leaves focus on the
 * item that has it; when that item goes, focus goes to its shelf's first.
 */
@Composable
internal fun HomePlace(state: AppState) {
  val data = state.data
  val library = data.library
  val sync by data.romm.sync.collectAsState()
  val played by remember(data) { data.recentlyPlayed(SHELF_SIZE) }.collectAsState(null)
  val added by remember(library) { library.recentlyAdded(SHELF_SIZE) }.collectAsState(null)
  val platforms by remember(data) { data.shelves.platforms() }.collectAsState(null)
  val collections by remember(data) { data.shelves.collections() }.collectAsState(null)
  val statuses by remember(data) { data.downloads.statuses() }.collectAsState(emptyMap())
  val names = rememberPlatformNames(state)
  val settings = data.settings.settings.collectAsState().value.home
  // Outlives the menus, which start work that ends after they close.
  val scope = rememberCoroutineScope()
  var menuFor by remember { mutableStateOf<Focused?>(null) }
  var optionsOpen by remember { mutableStateOf(false) }
  // Whether focus has gone to the first game played as Home opened, and what had it before.
  var opened by rememberSaveable { mutableStateOf(false) }
  var landedOn by remember { mutableStateOf<Focused?>(null) }

  val shelves =
    HomeShelves(
      played ?: emptyList(),
      platforms ?: emptyList(),
      collections ?: emptyList(),
      added ?: emptyList(),
    )
  val loaded = played != null && added != null && platforms != null && collections != null
  // The first sync fills the cache a piece at a time, so Home waits for all of it, with the
  // first game played there to take focus.
  val waiting =
    !loaded ||
      sync == SyncStatus.FirstSync ||
      (!shelves.hasGames && (sync == SyncStatus.NotStarted || sync == SyncStatus.Syncing))
  val shown = settings.visible.filterNot(shelves::isEmpty)
  val heroKey = shelves.played.firstOrNull()?.let { gameKey(HomeShelf.RecentlyPlayed, it) }
  val focused = state.focused
  val focusedGame = (focused as? Focused.OnGame)?.game
  val plays = focusedGame != null && statusOf(focusedGame, statuses) is RomStatus.OnDevice
  val hasItem = !waiting && focused != null && shown.isNotEmpty()

  fun openGame(game: LibraryGame, status: RomStatus) {
    // A game that isn't on the device opens its page, where Download has focus.
    val play = status is RomStatus.OnDevice
    state.navigator.push(Screen.Game(game.key, game.title, play = play))
  }

  Box(
    Modifier.fillMaxSize().onAction { action ->
      when {
        action == Action.Menu && hasItem -> menuFor = focused
        action == Action.Options && !waiting -> optionsOpen = true
        else -> return@onAction false
      }
      true
    },
  ) {
    FocusScope(Modifier.fillMaxSize(), initialFocus = heroKey) {
      val homeScope = LocalFocusScope.current
      // Home opens on the first game played. As the first sync ends its shelf can land a moment
      // after the others, which took focus first, so focus goes to it then, unless the player has
      // moved on.
      LaunchedEffect(waiting, heroKey, focused) {
        if (opened || waiting) return@LaunchedEffect
        if (landedOn == null) landedOn = focused
        when {
          focused != null && landedOn != null && focused != landedOn -> opened = true
          heroKey != null -> {
            opened = true
            homeScope?.focus(heroKey)
          }
          // Nothing played yet. Play history can land a moment after the rest, so Home waits a
          // little for it; after that, a game played later, such as on another device, doesn't
          // take focus from where the player is.
          focused != null -> {
            delay(HERO_GRACE)
            opened = true
          }
        }
      }
      Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
          when {
            waiting -> Placeholders(settings.visible)
            !shelves.hasGames ->
              if (sync == SyncStatus.Synced) {
                EmptyState("No games", detail = "RomM library empty")
              } else {
                EmptyState(sync.label, detail = "Library not synced yet")
              }
            shown.isEmpty() -> EmptyState("All shelves off", detail = "Home options")
            else ->
              Shelves(state, shown, shelves, statuses, names, ::openGame) { tab, shelfKey ->
                state.openShelf(tab, shelfKey, OpenedFrom.Home)
              }
          }
        }
        HintBar(
          buildList {
            if (hasItem) add(Hint(Action.Confirm, if (plays) "Play" else "Open"))
            if (hasItem) add(Hint(Action.Menu, "Menu"))
            add(Hint(Action.Search, "Search"))
            if (!waiting) add(Hint(Action.Options, "Options"))
          },
        )
      }
      menuFor?.let { item -> ItemMenu(state, item, scope, onDismissRequest = { menuFor = null }) }
      if (optionsOpen) {
        HomeOptions(
          settings,
          onChange = { home -> data.settings.update { it.copy(home = home) } },
          onDismissRequest = { optionsOpen = false },
        )
      }
    }
  }
}

/** The focus key and test tag of [game]'s cover on [shelf]: the same wherever the shelf puts it. */
private fun gameKey(shelf: HomeShelf, game: LibraryGame): String =
  when (val key = game.key) {
    is GameKey.Romm -> "${shelf.name}:${key.romId}"
    is GameKey.Local -> "${shelf.name}:local:${key.path}"
  }

/** The [shown] shelves, each in a row that scrolls sideways, under one another. */
@Composable
private fun Shelves(
  state: AppState,
  shown: List<HomeShelf>,
  shelves: HomeShelves,
  statuses: Map<Long, RomStatus>,
  names: Map<Long, String>,
  onOpenGame: (LibraryGame, RomStatus) -> Unit,
  onOpenShelf: (LibraryTab, String) -> Unit,
) {
  val metrics = Design.metrics
  FocusLazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = Space.s, bottom = Space.xl),
  ) {
    for (shelf in shown) {
      item(key = shelf.name) {
        Shelf(shelf.title, Modifier.testTag("shelf:${shelf.name}")) {
          ShelfRow {
            when (shelf) {
              HomeShelf.RecentlyPlayed,
              HomeShelf.RecentlyAdded -> {
                val games = if (shelf == HomeShelf.RecentlyPlayed) shelves.played else shelves.added
                itemsIndexed(games, key = { _, game -> gameKey(shelf, game) }) { index, game ->
                  val status = statusOf(game, statuses)
                  val platform = platformName(game, names)
                  // The first game played is the larger one.
                  val hero = shelf == HomeShelf.RecentlyPlayed && index == 0
                  CoverTile(
                    gameKey(shelf, game),
                    coverArt(game, platform, large = hero),
                    if (hero) metrics.heroCoverHeight else metrics.shelfCoverHeight,
                    Modifier.describes(state, Focused.OnGame(game)),
                    facts = gameFacts(game, platform),
                    mark = coverMark(game, status),
                    description = coverDescription(game, status),
                    onConfirm = { onOpenGame(game, status) },
                  )
                }
              }
              HomeShelf.Platforms ->
                items(shelves.platforms, key = { "platform:${it.platform.id}" }) { shelf ->
                  val platform = shelf.platform
                  val key = LibraryShelf.OfPlatform(platform).key
                  PlatformTile(
                    key,
                    platform.name,
                    platform.slug,
                    Modifier.width(metrics.tileWidth)
                      .describes(state, Focused.OnPlatform(platform)),
                    facts = shelfFacts(shelf.games, shelf.onDevice),
                    onConfirm = { onOpenShelf(LibraryTab.Platforms, key) },
                  )
                }
              HomeShelf.Collections ->
                items(shelves.collections, key = { "${it.collection.kind}:${it.collection.id}" }) {
                  shelf ->
                  val collection = shelf.collection
                  val key = LibraryShelf.OfCollection(collection).key
                  CollectionTile(
                    key,
                    collection.name,
                    Modifier.width(metrics.tileWidth)
                      .describes(state, Focused.OnCollection(collection)),
                    facts = shelfFacts(shelf.games, shelf.onDevice),
                    onConfirm = { onOpenShelf(LibraryTab.Collections, key) },
                  )
                }
            }
          }
        }
      }
    }
  }
}

private fun shelfFacts(games: Int, onDevice: Int) =
  "${gameCount(games)} · ${onDeviceCount(onDevice)}"

/** Quiet stand-ins for the [shown] shelves before the first sync, so Home never waits blank. */
@Composable
private fun Placeholders(shown: List<HomeShelf>) {
  val metrics = Design.metrics
  Column(Modifier.fillMaxSize().padding(top = Space.s).testTag("home:placeholders")) {
    for (shelf in shown) {
      Shelf(shelf.title) {
        ShelfRow {
          when (shelf) {
            HomeShelf.RecentlyPlayed,
            HomeShelf.RecentlyAdded ->
              items(8) { index ->
                val hero = shelf == HomeShelf.RecentlyPlayed && index == 0
                PlaceholderCover(if (hero) metrics.heroCoverHeight else metrics.shelfCoverHeight)
              }
            HomeShelf.Platforms,
            HomeShelf.Collections -> items(6) { PlaceholderTile() }
          }
        }
      }
    }
  }
}

/**
 * Home's options: a toggle for each shelf, in the order they show, with Up and Down beside it to
 * move it. Each change applies at once, and the dialog stays open for the next.
 */
@Composable
private fun HomeOptions(
  settings: HomeSettings,
  onChange: (HomeSettings) -> Unit,
  onDismissRequest: () -> Unit,
) {
  val order = settings.shelves
  Dialog(onDismissRequest, title = "Home", initialFocus = "options:${order.first().name}") {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      for ((index, shelf) in order.withIndex()) {
        // Keyed by shelf, so focus follows a shelf as it moves.
        key(shelf) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            ToggleRow(
              "options:${shelf.name}",
              shelf.title,
              checked = shelf !in settings.hidden,
              onToggle = { on -> onChange(if (on) settings.show(shelf) else settings.hide(shelf)) },
              modifier = Modifier.weight(1f),
            )
            Button(
              "options:up:${shelf.name}",
              "Up",
              onConfirm = { onChange(settings.moveUp(shelf, order)) },
              kind = ButtonKind.Quiet,
              enabled = index > 0,
            )
            Button(
              "options:down:${shelf.name}",
              "Down",
              onConfirm = { onChange(settings.moveDown(shelf, order)) },
              kind = ButtonKind.Quiet,
              enabled = index < order.lastIndex,
            )
          }
        }
      }
    }
  }
}
