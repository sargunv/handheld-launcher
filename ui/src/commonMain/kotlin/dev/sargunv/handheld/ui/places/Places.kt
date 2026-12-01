package dev.sargunv.handheld.ui.places

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.ViewModelProvider
import androidx.navigation3.runtime.NavEntry
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.ui.about.AboutModel
import dev.sargunv.handheld.ui.about.AboutScreen
import dev.sargunv.handheld.ui.about.AboutSecondary
import dev.sargunv.handheld.ui.about.LicenceScreen
import dev.sargunv.handheld.ui.design.GameStart
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PageName
import dev.sargunv.handheld.ui.design.TabPages
import dev.sargunv.handheld.ui.design.TabPlate
import dev.sargunv.handheld.ui.design.Tabs
import dev.sargunv.handheld.ui.design.TabsState
import dev.sargunv.handheld.ui.design.Turning
import dev.sargunv.handheld.ui.design.rememberTabsState
import dev.sargunv.handheld.ui.downloads.DownloadsPlace
import dev.sargunv.handheld.ui.downloads.DownloadsSecondary
import dev.sargunv.handheld.ui.downloads.downloadsModel
import dev.sargunv.handheld.ui.game.DetailsModel
import dev.sargunv.handheld.ui.game.DetailsScreen
import dev.sargunv.handheld.ui.game.DetailsSecondary
import dev.sargunv.handheld.ui.game.GameModel
import dev.sargunv.handheld.ui.game.GameScreen
import dev.sargunv.handheld.ui.game.GameSecondary
import dev.sargunv.handheld.ui.game.OpenWithScope
import dev.sargunv.handheld.ui.game.OpenWithScreen
import dev.sargunv.handheld.ui.game.OpenWithScreenModel
import dev.sargunv.handheld.ui.game.OpenWithSecondary
import dev.sargunv.handheld.ui.home.HomePlace
import dev.sargunv.handheld.ui.home.HomeSecondary
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.library.LibraryPage
import dev.sargunv.handheld.ui.library.LibrarySecondary
import dev.sargunv.handheld.ui.library.ShelfPages
import dev.sargunv.handheld.ui.library.ShelfTabs
import dev.sargunv.handheld.ui.library.progress
import dev.sargunv.handheld.ui.library.rememberOpenShelves
import dev.sargunv.handheld.ui.manual.ManualModel
import dev.sargunv.handheld.ui.manual.ManualScreen
import dev.sargunv.handheld.ui.manual.ManualSecondary
import dev.sargunv.handheld.ui.navigation.BackHandler
import dev.sargunv.handheld.ui.navigation.HoldersOf
import dev.sargunv.handheld.ui.navigation.NavigationHost
import dev.sargunv.handheld.ui.navigation.Navigator
import dev.sargunv.handheld.ui.saves.SaveHistoryScreen
import dev.sargunv.handheld.ui.search.SearchModel
import dev.sargunv.handheld.ui.search.SearchScreen
import dev.sargunv.handheld.ui.search.SearchSecondary
import dev.sargunv.handheld.ui.settings.SettingsPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine

/**
 * The tabs along the top, in the order L and R switch them: Home, the Library's views of the
 * library, which [libraryTab] names, then Downloads and Settings.
 */
enum class Place(val title: String, val libraryTab: LibraryTab? = null) {
  Home("Home"),
  OnDevice(LibraryTab.OnDevice),
  Platforms(LibraryTab.Platforms),
  Collections(LibraryTab.Collections),
  AllGames(LibraryTab.AllGames),
  Downloads("Downloads"),
  Settings("Settings");

  constructor(tab: LibraryTab) : this(tab.title, tab)
}

/** The tab that shows the Library's [this]. */
val LibraryTab.place: Place
  get() = Place.entries.first { it.libraryTab == this }

/** The signed-in app's top screen. */
@Composable
fun MainPrimary(state: AppState) {
  // Each place is a focus scope, which keeps its focus and scroll positions while another place,
  // or a screen over the places, shows. Each start over on Home gives Home new ones.
  val places = rememberSaveableStateHolder()
  var homeStart by rememberSaveable { mutableIntStateOf(0) }
  LaunchedEffect(state, places) {
    state.homeStarts.collect {
      state.home.startOver()
      places.removeState(homeKey(homeStart))
      homeStart++
      state.navigator.backToStart()
      state.showPlace(Place.Home)
    }
  }
  LaunchedEffect(state) { state.followAdoptions() }
  val playing by state.platform.launcher.playing.collectAsState()
  GameStart(starting = playing != null)
  NavigationHost(
    state.navigator,
    // Y opens search from any screen; a dialog that's open keeps it.
    Modifier.fillMaxSize().onAction { action ->
      if (action == Action.Search) state.openSearch()
      action == Action.Search
    },
  ) { screen ->
    when (screen) {
      Screen.Places -> NavEntry(screen) { PlacesScreen(state, places, homeKey(homeStart)) }
      is Screen.Game -> NavEntry(screen) { GameScreen(state, screen) }
      is Screen.OpenWith -> NavEntry(screen) { OpenWithScreen(state, screen) }
      is Screen.Details -> NavEntry(screen) { DetailsScreen(state, screen) }
      is Screen.Manual -> NavEntry(screen) { ManualScreen(state, screen) }
      is Screen.SaveHistory -> NavEntry(screen) { SaveHistoryScreen(state, screen) }
      Screen.About ->
        NavEntry(screen) {
          AboutScreen(state) { state.navigator.push(Screen.Licence(it.uniqueId, it.name)) }
        }
      is Screen.Licence ->
        NavEntry(screen) { LicenceScreen(state, screen.componentId, screen.name) }
      Screen.Search -> NavEntry(screen) { SearchScreen(state) }
    }
  }
}

/**
 * The signed-in app's bottom screen: it describes the focused item. It's a composition of its own,
 * on its own display on a handheld with two, so it reads the current entry's holders from the
 * navigator, the same ones the upper screen has.
 *
 * A screen shows here once its holder has what its page needs, so the page is whole from its first
 * frame. Until then, the page that showed stays. Back finds the screen under it as its holder kept
 * it, so that shows at once.
 */
@Composable
fun MainSecondary(state: AppState) {
  val current = state.navigator.current
  // Keyed, so a new screen's readiness never starts from the last one's.
  val ready = key(current) { remember(state) { state.lowerReady(current) }.collectAsState().value }
  var last by remember { mutableStateOf(current) }
  val screen = if (ready) current else last
  SideEffect { last = screen }
  HoldersOf(state.navigator, screen) { LowerScreen(state, screen) }
}

/**
 * Whether [screen]'s holder has what the lower screen's page needs, as its first read. A screen
 * whose page is made from what's in memory always has.
 */
private fun AppState.lowerReady(screen: Screen): StateFlow<Boolean> {
  val owner = navigator.owner(Navigator.contentKey(screen))
  return when (screen) {
    is Screen.Game ->
      ViewModelProvider.create(owner, GameModel.factory(this, screen.key))[GameModel::class].ready
    is Screen.SaveHistory -> {
      val key = GameKey.Romm(screen.romId)
      ViewModelProvider.create(owner, GameModel.factory(this, key))[GameModel::class].ready
    }
    is Screen.Details ->
      ViewModelProvider.create(owner, DetailsModel.factory(this, screen.key))[DetailsModel::class]
        .ready
    is Screen.OpenWith ->
      ViewModelProvider.create(owner, OpenWithScreenModel.factory(this, screen.scope))[
          OpenWithScreenModel::class]
        .ready
    is Screen.Manual ->
      ViewModelProvider.create(owner, ManualModel.factory(this, screen.romId))[ManualModel::class]
        .ready
    Screen.About ->
      ViewModelProvider.create(owner, AboutModel.factory(this, null))[AboutModel::class].ready
    is Screen.Licence ->
      ViewModelProvider.create(owner, AboutModel.factory(this, screen.componentId))[
          AboutModel::class]
        .ready
    Screen.Search ->
      ViewModelProvider.create(owner, SearchModel.factory(this))[SearchModel::class].ready
    Screen.Places -> Ready
  }
}

private val Ready = MutableStateFlow(true).asStateFlow()

/**
 * The tag of a part of the lower screen that RomM says, once asked, such as a game's achievements.
 * It fills the place held for it, so nothing else moves as it comes.
 */
internal const val SERVER_PART = "server-part"

@Composable
private fun LowerScreen(state: AppState, screen: Screen) {
  // Each draws its own page, with the shortcuts it has on the page's plate.
  Box(Modifier.fillMaxSize().testTag(LOWER_SCREEN)) {
    when (screen) {
      is Screen.Game -> GameSecondary(state, screen.key)
      is Screen.OpenWith -> LowerPage { OpenWithSecondary(state, screen) }
      is Screen.Details -> LowerPage { DetailsSecondary(state, screen) }
      is Screen.Manual -> ManualSecondary(state, screen)
      // The game's screenshots and history, as on its page, which plays it.
      is Screen.SaveHistory -> GameSecondary(state, GameKey.Romm(screen.romId), playable = false)
      Screen.About -> LowerPage { AboutSecondary(state) }
      is Screen.Licence -> LowerPage { AboutSecondary(state, screen.componentId) }
      Screen.Search -> SearchSecondary(state)
      Screen.Places ->
        when (state.place) {
          Place.Home -> HomeSecondary(state)
          Place.OnDevice,
          Place.Platforms,
          Place.Collections,
          Place.AllGames -> LibrarySecondary(state)
          Place.Downloads -> DownloadsSecondary(state)
          Place.Settings -> LowerPage {}
        }
    }
  }
}

/** The lower screen's tag, which tools find it by. */
internal const val LOWER_SCREEN = "lower"

/**
 * Puts the ROM's screens in place of a local game's in the back stack once the adopt step has
 * handed what was kept for the file to the ROM. It runs until cancelled.
 */
private suspend fun AppState.followAdoptions() {
  val backStack = snapshotFlow { navigator.backStack.toList() }
  combine(data.adopter.handedOver, backStack) { handedOver, screens ->
      val roms = handedOver.associate { it.local to it.rom }
      for (screen in screens) {
        val replacement =
          when (screen) {
            is Screen.Game ->
              roms[screen.key]
                ?.let { data.library.rom(it.romId) }
                ?.let { Screen.Game(it.id, it.title) }
            is Screen.Details ->
              roms[screen.key]
                ?.let { data.library.rom(it.romId) }
                ?.let { Screen.Details(it.key, it.title) }
            is Screen.OpenWith ->
              (screen.scope as? OpenWithScope.Game)
                ?.let { roms[it.game] }
                ?.let { screen.copy(scope = OpenWithScope.Game(it)) }
            else -> null
          }
        if (replacement != null) navigator.replace(screen, replacement)
      }
    }
    .collect()
}

private fun homeKey(start: Int) = "${Place.Home.name}:$start"

/** What a local game is marked with, wherever it shows. */
internal const val NOT_ON_SERVER = "Not on your server"

internal fun gameCount(count: Int) = if (count == 1) "1 game" else "$count games"

/**
 * How many [games] a shelf holds and how many of them are [onDevice], as in "14 games, 6 on
 * device", "5 games, all on device" or "8 games".
 */
internal fun shelfFacts(games: Int, onDevice: Int): String =
  when {
    onDevice <= 0 -> gameCount(games)
    onDevice >= games && games > 1 -> "${gameCount(games)}, all on device"
    else -> "${gameCount(games)}, $onDevice on device"
  }

/** Where a game on the device is. */
internal const val ON_THIS_DEVICE = "On this device"

/** Whether a game with this status is on the device, in words. */
internal val RomStatus.where: String
  get() =
    when (this) {
      is RomStatus.OnDevice -> ON_THIS_DEVICE
      RomStatus.Queued,
      is RomStatus.Downloading -> "Downloading"
      is RomStatus.Failed,
      RomStatus.NotOnDevice -> "Not on this device"
    }

/**
 * What accessibility services say for a game's cover: its title, whether it's on the device, which
 * the cover only marks, and for a local game, that it isn't on the server.
 */
internal fun coverDescription(game: LibraryGame, status: RomStatus): String {
  val percent =
    (status as? RomStatus.Downloading)?.progress?.let { " ${(it * 100).toInt()}%" }.orEmpty()
  val local = if (game is LocalGame) ", ${NOT_ON_SERVER.lowercase()}" else ""
  return "${game.title}, ${status.where.lowercase()}$percent$local"
}

/**
 * The tabs along the top and their pages, which L and R, a tap on a tab, a drag of the tabs or a
 * swipe across the page switch, stopping at the ends. Inside a platform or a collection, its
 * neighbors take the tabs' place. Back on any tab but Home goes to Home; on Home it does nothing.
 */
@Composable
private fun PlacesScreen(state: AppState, places: SaveableStateHolder, homeKey: String) {
  // Made with the places, so Downloads has its queue's games the first time it shows.
  downloadsModel(state)
  // Each grid of games, sort and filter keeps its own focus and scroll position.
  val gridStates = rememberSaveableStateHolder()
  val tabs =
    rememberTabsState(state.place.ordinal, Place.entries.size) {
      state.showPlace(Place.entries[it])
    }
  val shelves = rememberOpenShelves(state)
  BackHandler(
    onBack = { state.showPlace(Place.Home) },
    Modifier.fillMaxSize().onAction { action ->
      // At either end, L and R stay where they are.
      val step =
        when (action) {
          Action.PreviousShelf -> -1
          Action.NextShelf -> 1
          else -> return@onAction false
        }
      Place.entries.getOrNull(state.place.ordinal + step)?.let(state::showPlace)
      true
    },
    enabled = state.place != Place.Home,
  ) {
    Column(Modifier.fillMaxSize()) {
      TabPlate { if (shelves != null) ShelfTabs(shelves) else PlaceTabs(state, tabs) }
      // The tab names the place; this says it as the page's heading.
      PageName(state.place.title, Modifier.testTag("place:${state.place.name}"))
      // A shelf's games open from its tile, and Back returns to it.
      Turning(
        shelves != null,
        order = { if (it) 1 else 0 },
        Modifier.fillMaxWidth().weight(1f),
        into = true,
      ) { open ->
        if (open && shelves != null) {
          ShelfPages(state, shelves, gridStates)
        } else {
          TabPages(tabs, Modifier.fillMaxSize(), key = { Place.entries[it] }) { index ->
            val place = Place.entries[index]
            places.SaveableStateProvider(if (place == Place.Home) homeKey else place.name) {
              PlacePage(state, place, gridStates)
            }
          }
        }
      }
    }
  }
}

/** The page of [place]. */
@Composable
private fun PlacePage(state: AppState, place: Place, gridStates: SaveableStateHolder) {
  when (place) {
    Place.Home -> HomePlace(state)
    Place.OnDevice,
    Place.Platforms,
    Place.Collections,
    Place.AllGames -> LibraryPage(state, checkNotNull(place.libraryTab), gridStates)
    Place.Downloads ->
      DownloadsPlace(state) { state.navigator.push(Screen.Game(it.romId, it.title)) }
    Place.Settings -> SettingsPage(state) { state.navigator.push(Screen.About) }
  }
}

/** The places' tabs, which count the download queue on Downloads'. */
@Composable
private fun PlaceTabs(state: AppState, tabs: TabsState) {
  val queued = state.data.downloads.queue.collectAsState().value.size
  val places = Place.entries
  Tabs(
    places.map { it.title },
    tabs,
    badge = { if (places[it] == Place.Downloads && queued > 0) "$queued" else null },
    description = {
      if (places[it] == Place.Downloads && queued > 0) "${places[it].title}, $queued in the queue"
      else null
    },
    tabModifier = { Modifier.testTag("places:tab:${places[it].name}") },
  )
}
