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
import dev.sargunv.handheld.ui.design.TabPlate
import dev.sargunv.handheld.ui.design.TabTier
import dev.sargunv.handheld.ui.design.Tabs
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
import dev.sargunv.handheld.ui.library.LibraryHeader
import dev.sargunv.handheld.ui.library.LibraryPlace
import dev.sargunv.handheld.ui.library.LibrarySecondary
import dev.sargunv.handheld.ui.library.progress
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
import dev.sargunv.handheld.ui.settings.SettingsSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine

/** The top-level pages, which the tabs along the top switch, and L2 and R2. */
enum class Place(val title: String) {
  Home("Home"),
  Library("Library"),
  Downloads("Downloads"),
  Settings("Settings"),
}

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
          Place.Downloads -> DownloadsSecondary(state)
          Place.Library -> LibrarySecondary(state)
          Place.Settings -> LowerPage { SettingsSecondary(state) }
          Place.Home -> HomeSecondary(state)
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
 * The top-level places, one at a time under the tabs that switch them, with L2 and R2. The
 * Library's own tabs show under the places, on the same plate. Back on any place but Home goes to
 * Home; on Home it does nothing.
 */
@Composable
private fun PlacesScreen(state: AppState, places: SaveableStateHolder, homeKey: String) {
  // Made with the places, so Downloads has its queue's games the first time it shows.
  downloadsModel(state)
  BackHandler(
    onBack = { state.showPlace(Place.Home) },
    Modifier.fillMaxSize().onAction { action ->
      // At either end, L2 and R2 stay where they are.
      val step =
        when (action) {
          Action.PreviousPlace -> -1
          Action.NextPlace -> 1
          else -> return@onAction false
        }
      Place.entries.getOrNull(state.place.ordinal + step)?.let(state::showPlace)
      true
    },
    enabled = state.place != Place.Home,
  ) {
    Column(Modifier.fillMaxSize()) {
      TabPlate {
        PlaceTabs(state)
        if (state.place == Place.Library) LibraryHeader(state)
      }
      // The tab names the place; this says it as the page's heading.
      PageName(state.place.title, Modifier.testTag("place:${state.place.name}"))
      Box(Modifier.fillMaxWidth().weight(1f)) {
        places.SaveableStateProvider(if (state.place == Place.Home) homeKey else state.place.name) {
          when (state.place) {
            Place.Home -> HomePlace(state)
            Place.Library -> LibraryPlace(state)
            Place.Downloads ->
              DownloadsPlace(state) { state.navigator.push(Screen.Game(it.romId, it.title)) }
            Place.Settings -> SettingsPage(state) { state.navigator.push(Screen.About) }
          }
        }
      }
    }
  }
}

/** The places' tabs, which count the download queue on Downloads'. */
@Composable
private fun PlaceTabs(state: AppState) {
  val queued = state.data.downloads.queue.collectAsState().value.size
  val places = Place.entries
  Tabs(
    places.map { it.title },
    selected = state.place.ordinal,
    onSelect = { state.showPlace(places[it]) },
    tier = TabTier.Places,
    previous = Action.PreviousPlace,
    next = Action.NextPlace,
    badge = { if (places[it] == Place.Downloads && queued > 0) "$queued" else null },
    description = {
      if (places[it] == Place.Downloads && queued > 0) "${places[it].title}, $queued in the queue"
      else null
    },
    tabModifier = { Modifier.testTag("places:tab:${places[it].name}") },
  )
}
