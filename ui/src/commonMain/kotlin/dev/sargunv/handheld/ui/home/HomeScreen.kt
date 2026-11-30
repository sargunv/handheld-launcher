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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.romm.SyncStatus
import dev.sargunv.handheld.data.settings.HomeSettings
import dev.sargunv.handheld.data.settings.HomeShelf
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.ButtonKind
import dev.sargunv.handheld.ui.design.CollectionStack
import dev.sargunv.handheld.ui.design.CoverTile
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Dialog
import dev.sargunv.handheld.ui.design.EmptyState
import dev.sargunv.handheld.ui.design.PlaceholderCover
import dev.sargunv.handheld.ui.design.PlaceholderTile
import dev.sargunv.handheld.ui.design.PlatformTile
import dev.sargunv.handheld.ui.design.Shelf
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
import dev.sargunv.handheld.ui.places.SyncHintBar
import dev.sargunv.handheld.ui.places.coverArt
import dev.sargunv.handheld.ui.places.coverDescription
import dev.sargunv.handheld.ui.places.coverMark
import dev.sargunv.handheld.ui.places.gameFacts
import dev.sargunv.handheld.ui.places.label
import dev.sargunv.handheld.ui.places.platformName
import dev.sargunv.handheld.ui.places.rememberStackCovers
import dev.sargunv.handheld.ui.places.shelfFacts

/**
 * Home: the shelves in the order the player set, Recently played first by default, its first game
 * focused as Home opens. A opens a game's page, where its primary action plays or downloads it; on
 * a platform or a collection it opens its games as the Library does. X opens the focused item's
 * menu, and Select Home's options, which turn each shelf on or off and reorder them.
 *
 * Before the first sync, the shelves show placeholders. A sync that lands later leaves focus on the
 * item that has it; when that item goes, focus goes to its shelf's first.
 */
@Composable
internal fun HomePlace(state: AppState) {
  val data = state.data
  val home = homeModel(state)
  val sync by data.romm.sync.collectAsStateWithLifecycle()
  val loadedShelves by home.shelves.collectAsStateWithLifecycle()
  val statuses = data.statuses.collectAsStateWithLifecycle().value.orEmpty()
  val names = data.platformNames.collectAsStateWithLifecycle().value.orEmpty()
  val settings = data.settings.settings.collectAsStateWithLifecycle().value.home
  // Outlives the menus, which start work that ends after they close.
  val scope = rememberCoroutineScope()
  var menuFor by remember { mutableStateOf<Focused?>(null) }
  var optionsOpen by remember { mutableStateOf(false) }
  // Whether Home's opening is over, once the first game played has focus or the player moved,
  // and where focus first landed, to tell whether they have.
  var opened by rememberSaveable { mutableStateOf(false) }
  var landedOn by remember { mutableStateOf<Focused?>(null) }

  val shelves = loadedShelves ?: HomeShelves(emptyList(), emptyList(), emptyList(), emptyList())
  val loaded = loadedShelves != null
  // The first sync fills the cache a piece at a time, so Home waits for all of it, with the
  // first game played there to take focus.
  val waiting =
    !loaded ||
      sync == SyncStatus.FirstSync ||
      (!shelves.hasGames && (sync == SyncStatus.NotStarted || sync == SyncStatus.Syncing))
  val shown = settings.visible.filterNot(shelves::isEmpty)
  val firstPlayed = shelves.played.firstOrNull()?.let { gameKey(HomeShelf.RecentlyPlayed, it) }
  val focused by home.focused.collectAsStateWithLifecycle()
  val hasItem = !waiting && focused != null && shown.isNotEmpty()

  fun openGame(game: LibraryGame) {
    state.navigator.push(Screen.Game(game.key, game.title))
  }

  Box(
    Modifier.fillMaxSize().onAction { action ->
      when {
        action == Action.Options && !waiting -> optionsOpen = true
        else -> return@onAction false
      }
      true
    },
  ) {
    FocusScope(Modifier.fillMaxSize(), initialFocus = firstPlayed) {
      val homeScope = LocalFocusScope.current
      // Home opens on the first game played, and focus rests there until the player moves it.
      // The library's shelves land one by one, Recently played sometimes last, so until the
      // player moves, focus goes to the first game played whenever it lands. Once they move,
      // nothing that lands takes focus.
      LaunchedEffect(waiting, firstPlayed, focused) {
        if (opened || waiting) return@LaunchedEffect
        if (landedOn == null) landedOn = focused
        when {
          focused != null && landedOn != null && focused != landedOn -> opened = true
          firstPlayed != null -> {
            opened = true
            homeScope?.focus(firstPlayed)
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
              Shelves(
                data,
                home,
                shown,
                shelves,
                statuses,
                names,
                ::openGame,
                onMenu = { menuFor = it },
              ) { tab, shelfKey ->
                state.openShelf(tab, shelfKey, OpenedFrom.Home)
              }
          }
        }
        SyncHintBar(
          state,
          buildList {
            if (hasItem) add(Hint(Action.Confirm, "Open"))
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

/**
 * The [shown] shelves, each in a row that scrolls sideways, under one another, from just under the
 * places' tabs: Home has no header of its own.
 */
@Composable
private fun Shelves(
  data: HandheldData,
  home: HomeModel,
  shown: List<HomeShelf>,
  shelves: HomeShelves,
  statuses: Map<Long, RomStatus>,
  names: Map<Long, String>,
  onOpenGame: (LibraryGame) -> Unit,
  onMenu: (Focused) -> Unit,
  onOpenShelf: (LibraryTab, String) -> Unit,
) {
  // Each item opens its own menu, so it's that item's however focus came to it, as by a press.
  fun menuOf(item: Focused): (Action) -> Boolean = { action ->
    if (action == Action.Menu) onMenu(item)
    action == Action.Menu
  }
  val metrics = Design.metrics
  FocusLazyColumn(
    modifier = Modifier.fillMaxSize(),
    // The places' tabs above end the screen's top, so the first shelf needs only a little room for
    // a cover lifting.
    contentPadding = PaddingValues(top = Space.m, bottom = Space.xl),
  ) {
    for (shelf in shown) {
      item(key = shelf.name) {
        val modifier = Modifier.testTag("shelf:${shelf.name}")
        when (shelf) {
          HomeShelf.RecentlyPlayed,
          HomeShelf.RecentlyAdded ->
            Shelf(shelf.title, metrics.shelfCoverHeight, modifier) {
              val games = if (shelf == HomeShelf.RecentlyPlayed) shelves.played else shelves.added
              // Every cover is the same size, so only focus makes one larger.
              items(games, key = { game -> gameKey(shelf, game) }) { game ->
                val status = statusOf(game, statuses)
                val platform = platformName(game, names)
                CoverTile(
                  gameKey(shelf, game),
                  coverArt(game, platform),
                  metrics.shelfCoverHeight,
                  Modifier.onFocused { home.focus(HomeItem.Game(shelf, game.key)) },
                  facts = gameFacts(game, platform),
                  mark = coverMark(game, status),
                  description = coverDescription(game, status),
                  onConfirm = { onOpenGame(game) },
                  onAction = menuOf(Focused.OnGame(game)),
                )
              }
            }
          HomeShelf.Platforms ->
            Shelf(shelf.title, metrics.platformTileHeight, modifier, labels = false) {
              items(shelves.platforms, key = { "platform:${it.platform.id}" }) { shelf ->
                val platform = shelf.platform
                val key = LibraryShelf.OfPlatform(platform).key
                PlatformTile(
                  key,
                  platform.name,
                  platform.slug,
                  Modifier.width(metrics.tileWidth).onFocused {
                    home.focus(HomeItem.Platform(platform.id))
                  },
                  facts = shelfFacts(shelf.games, shelf.onDevice),
                  art = platform.artUrl,
                  onConfirm = { onOpenShelf(LibraryTab.Platforms, key) },
                  onAction = menuOf(Focused.OnPlatform(platform)),
                )
              }
            }
          HomeShelf.Collections ->
            Shelf(shelf.title, metrics.stackHeight, modifier) {
              items(shelves.collections, key = { "${it.collection.kind}:${it.collection.id}" }) {
                shelf ->
                val collection = shelf.collection
                val key = LibraryShelf.OfCollection(collection).key
                CollectionStack(
                  key,
                  collection.name,
                  rememberStackCovers(data, collection),
                  metrics.stackHeight,
                  Modifier.onFocused {
                    home.focus(HomeItem.Collection(collection.kind, collection.id))
                  },
                  facts = shelfFacts(shelf.games, shelf.onDevice),
                  onConfirm = { onOpenShelf(LibraryTab.Collections, key) },
                  onAction = menuOf(Focused.OnCollection(collection)),
                )
              }
            }
        }
      }
    }
  }
}

/** Calls [action] each time this item takes focus. */
private fun Modifier.onFocused(action: () -> Unit) = onFocusChanged {
  if (it.isFocused) action()
}

/** Quiet stand-ins for the [shown] shelves before the first sync, so Home never waits blank. */
@Composable
private fun Placeholders(shown: List<HomeShelf>) {
  val metrics = Design.metrics
  Column(Modifier.fillMaxSize().padding(top = Space.m).testTag("home:placeholders")) {
    for (shelf in shown) {
      when (shelf) {
        HomeShelf.RecentlyPlayed,
        HomeShelf.RecentlyAdded ->
          Shelf(shelf.title, metrics.shelfCoverHeight) {
            items(8) { PlaceholderCover(metrics.shelfCoverHeight) }
          }
        HomeShelf.Platforms ->
          Shelf(shelf.title, metrics.platformTileHeight, labels = false) {
            items(6) { PlaceholderTile() }
          }
        HomeShelf.Collections ->
          Shelf(shelf.title, metrics.stackHeight) {
            items(6) { PlaceholderCover(metrics.stackHeight) }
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
