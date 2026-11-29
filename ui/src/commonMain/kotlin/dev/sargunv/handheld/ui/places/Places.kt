package dev.sargunv.handheld.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.navigation3.runtime.NavEntry
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.about.AboutScreen
import dev.sargunv.handheld.ui.about.AboutSecondary
import dev.sargunv.handheld.ui.about.LicenceScreen
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.Cover
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.downloads.DownloadsPlace
import dev.sargunv.handheld.ui.downloads.DownloadsSecondary
import dev.sargunv.handheld.ui.game.DetailsScreen
import dev.sargunv.handheld.ui.game.DetailsSecondary
import dev.sargunv.handheld.ui.game.GameScreen
import dev.sargunv.handheld.ui.game.GameSecondary
import dev.sargunv.handheld.ui.game.OpenWithScope
import dev.sargunv.handheld.ui.game.OpenWithScreen
import dev.sargunv.handheld.ui.game.OpenWithSecondary
import dev.sargunv.handheld.ui.home.HomePlace
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.library.LibraryPlace
import dev.sargunv.handheld.ui.library.LibrarySecondary
import dev.sargunv.handheld.ui.library.progress
import dev.sargunv.handheld.ui.library.statusOf
import dev.sargunv.handheld.ui.manual.ManualScreen
import dev.sargunv.handheld.ui.manual.ManualSecondary
import dev.sargunv.handheld.ui.navigation.BackHandler
import dev.sargunv.handheld.ui.navigation.NavigationHost
import dev.sargunv.handheld.ui.search.SearchScreen
import dev.sargunv.handheld.ui.settings.SettingsPage
import dev.sargunv.handheld.ui.settings.SettingsSecondary
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine

/** The top-level pages, which the main menu goes to. */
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
      places.removeState(homeKey(homeStart))
      homeStart++
      state.navigator.backToStart()
      state.showPlace(Place.Home)
    }
  }
  LaunchedEffect(state) { state.followAdoptions() }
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

/** The signed-in app's bottom screen: it describes the focused item. */
@Composable
fun MainSecondary(state: AppState) {
  LowerPage {
    when (val screen = state.navigator.current) {
      is Screen.Game -> GameSecondary(state, screen)
      is Screen.OpenWith -> OpenWithSecondary(state, screen)
      is Screen.Details -> DetailsSecondary(state, screen)
      is Screen.Manual -> ManualSecondary(state, screen)
      Screen.About -> AboutSecondary(state)
      is Screen.Licence -> AboutSecondary(state, screen.componentId)
      Screen.Search -> FocusedDescription(state, state.focused)
      Screen.Places ->
        when (state.place) {
          Place.Downloads -> DownloadsSecondary(state)
          Place.Library -> LibrarySecondary(state)
          Place.Settings -> SettingsSecondary(state)
          Place.Home -> FocusedDescription(state, state.focused)
        }
    }
  }
}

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

/**
 * The lower screen's description of a shelf of games: its [title], how many [games] it holds and
 * how many are [onDevice] when that's known, and what it's [about].
 */
@Composable
internal fun ShelfDescription(title: String, games: Int, onDevice: Int?, about: String?) {
  Text(title, Modifier.semantics { heading() }, role = TextRole.LowerTitle)
  Text(
    listOfNotNull(gameCount(games), onDevice?.let(::onDeviceCount)).joinToString(" · "),
    role = TextRole.Facts,
  )
  if (!about.isNullOrBlank()) Text(about, role = TextRole.Body)
}

/** The lower screen's description of a game. */
@Composable
internal fun GameDescription(state: AppState, game: LibraryGame) {
  val library = state.data.library
  val platforms by remember(library) { library.platforms() }.collectAsState(emptyList())
  val statuses by
    remember(state.data.downloads) { state.data.downloads.statuses() }.collectAsState(emptyMap())
  val platform = platforms.find { it.id == game.platformId }?.name ?: game.platformSlug.value
  Row(horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
    Cover(
      CoverArt(
        game.title,
        game.platformSlug,
        platform,
        (game as? Rom)?.let { it.coverLargeUrl ?: it.coverSmallUrl },
      ),
      height = Design.metrics.lowerCoverHeight,
    )
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
      Text(game.title, Modifier.semantics { heading() }, role = TextRole.LowerTitle)
      Text(platform, role = TextRole.Facts)
      Text(statusOf(game, statuses).where, role = TextRole.Facts)
      if (game is LocalGame) {
        Text(NOT_ON_SERVER, Modifier.testTag("game:not-on-server"), role = TextRole.Facts)
      }
    }
  }
}

private fun homeKey(start: Int) = "${Place.Home.name}:$start"

/** What a local game is marked with, wherever it shows. */
internal const val NOT_ON_SERVER = "Not on your server"

internal fun gameCount(count: Int) = if (count == 1) "1 game" else "$count games"

internal fun onDeviceCount(count: Int) = "$count on this device"

/** Whether a game with this status is on the device, in words. */
internal val RomStatus.where: String
  get() =
    when (this) {
      is RomStatus.OnDevice -> "On this device"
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
 * The top-level places, one at a time under a header that names it. Back on any place but Home goes
 * to Home; on Home it does nothing.
 */
@Composable
private fun PlacesScreen(state: AppState, places: SaveableStateHolder, homeKey: String) {
  BackHandler(
    onBack = { state.showPlace(Place.Home) },
    Modifier.fillMaxSize(),
    enabled = state.place != Place.Home,
  ) {
    Column(Modifier.fillMaxSize()) {
      PlaceHeader(state.place, state)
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

/** The [place]'s name, with the sync's state as its status. */
@Composable
internal fun PlaceHeader(place: Place, state: AppState) {
  SyncPageHeader(place.title, state, titleModifier = Modifier.testTag("place:${place.name}"))
}

/**
 * A button in a menu.
 *
 * @param enabled whether pressing it does something now. Accessibility services say when it
 *   doesn't; it still takes focus.
 */
@Composable
internal fun MenuButton(
  key: String,
  label: String,
  enabled: Boolean = true,
  onConfirm: () -> Unit,
) {
  Button(key, label, onConfirm, enabled = enabled)
}
