package dev.sargunv.handheld.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Cover
import dev.sargunv.handheld.ui.design.CoverMosaic
import dev.sargunv.handheld.ui.design.CoverStrip
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.downloads.downloadFailedLabel
import dev.sargunv.handheld.ui.library.LibraryShelf
import dev.sargunv.handheld.ui.library.OpenedFrom
import dev.sargunv.handheld.ui.library.progress
import dev.sargunv.handheld.ui.library.statusOf
import kotlin.time.Clock
import kotlinx.coroutines.flow.flowOf

// The lower screen's descriptions of the focused item, which Home and the Library share. Each
// fills the lower screen's page, inside its LowerPage, and its touch buttons sit at the bottom.

/** How many covers a platform's strip or a collection's mosaic draws from. */
private const val DESCRIPTION_COVERS = 18

/**
 * The lower screen's description of [focused], as on Home: a game, a platform or a collection, with
 * its touch shortcuts. It draws nothing for anything else, or nothing focused.
 */
@Composable
fun FocusedDescription(state: AppState, focused: Focused?) {
  when (focused) {
    is Focused.OnGame -> FocusedGame(state, focused.game)
    is Focused.OnPlatform -> FocusedPlatform(state, focused.platform)
    is Focused.OnCollection -> FocusedCollection(state, focused.collection)
    is Focused.OnComponent,
    null -> Unit
  }
}

/**
 * A game on the lower screen: its cover, title and facts, where it is, the player's record with it,
 * its full summary, which touch scrolls, then what the screen [adds], and touch shortcuts to Play
 * or Download it and to its Game page.
 */
@Composable
fun FocusedGame(
  state: AppState,
  game: LibraryGame,
  adds: @Composable ColumnScope.() -> Unit = {},
) {
  val names = rememberPlatformNames(state)
  val platform = platformName(game, names)
  val status by
    remember(game) {
        when (game) {
          is Rom -> state.data.downloads.status(game)
          is LocalGame -> flowOf(RomStatus.OnDevice(game.path))
        }
      }
      .collectAsState(null)
  val record by remember(game.key) { state.data.record(game.key) }.collectAsState(null)
  val now = remember(record) { Clock.System.now() }
  val shown = status ?: statusOf(game, emptyMap())
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.l)) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
      Cover(
        coverArt(game, platform, large = true),
        Design.metrics.lowerCoverHeight,
        mark = coverMark(game, shown),
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(game.title, Modifier.semantics { heading() }, role = TextRole.LowerTitle, maxLines = 3)
        Text(
          gameFacts(game, platform, genres = 3),
          if (game is LocalGame) Modifier.testTag("game:not-on-server") else Modifier,
          role = TextRole.Facts,
        )
        Text(statusLabel(shown), role = TextRole.Facts)
        record?.let { Text(recordLine(it, now), role = TextRole.Facts) }
      }
    }
    // The full summary, which touch scrolls when it runs long.
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
      (game as? Rom)?.summary?.takeIf { it.isNotBlank() }?.let { Text(it, role = TextRole.Body) }
    }
    adds()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      val primary = touchPrimary(game, status)
      if (primary != null) {
        val (label, action) = primary
        TouchButton(
          label,
          { action(state) },
          Modifier.weight(1f),
          primary = true,
          tag = "touch:primary",
        )
      }
      TouchButton(
        "Game page",
        { state.navigator.push(Screen.Game(game.key, game.title)) },
        Modifier.weight(1f),
        tag = "touch:game",
      )
    }
  }
}

/**
 * Where a game with [status] is, in words: on the device, on its way, or why its download failed.
 */
private fun statusLabel(status: RomStatus): String =
  when (status) {
    is RomStatus.Downloading ->
      status.progress?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Downloading"
    RomStatus.Queued -> "Queued to download"
    is RomStatus.Failed -> downloadFailedLabel(status.error)
    else -> status.where
  }

/** The touch shortcut that gets or plays [game] for its [status], or null while it's on its way. */
private fun touchPrimary(
  game: LibraryGame,
  status: RomStatus?,
): Pair<String, (AppState) -> Unit>? =
  when (status) {
    is RomStatus.OnDevice ->
      "Play" to { state -> state.navigator.push(Screen.Game(game.key, game.title, play = true)) }
    RomStatus.NotOnDevice ->
      (game as? Rom)?.let { rom -> "Download" to { state -> state.data.downloads.enqueue(rom) } }
    is RomStatus.Failed ->
      (game as? Rom)?.let { rom ->
        "Retry download" to { state -> state.data.downloads.retry(rom.id) }
      }
    RomStatus.Queued,
    is RomStatus.Downloading,
    null -> null
  }

/**
 * A platform on the lower screen, in its hardware's tone: its name, how many games it has and how
 * many are on the device, a strip of its newest covers, and touch shortcuts to open its games and
 * to choose the app they open in.
 */
@Composable
fun FocusedPlatform(state: AppState, platform: Platform) {
  PlatformTone(platform.slug)
  val shelves by
    remember(state.data.shelves) { state.data.shelves.platforms() }.collectAsState(null)
  val counts = shelves?.find { it.platform.id == platform.id }
  val library = state.data.library
  val covers by
    remember(library, platform.id) {
        library.recentlyAddedOnPlatform(platform.id, DESCRIPTION_COVERS)
      }
      .collectAsState(emptyList())
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.l)) {
    ShelfHeading(platform.name, counts?.games, counts?.onDevice)
    CoverStrip(covers.map { coverArt(it, platform.name) }, Design.metrics.shelfCoverHeight)
    Spacer(Modifier.weight(1f))
    ShelfTouchButtons(
      state,
      openTab = LibraryTab.Platforms,
      shelfKey = LibraryShelf.OfPlatform(platform).key,
      title = platform.name,
      choices = openWithChoices(platform),
    )
  }
}

/**
 * A collection on the lower screen: its name, how many games it has and how many are on the device,
 * what it's about, a mosaic of its newest covers, and touch shortcuts to open its games and to
 * choose the app they open in, for each platform among them.
 */
@Composable
fun FocusedCollection(state: AppState, collection: Collection) {
  val shelves by
    remember(state.data.shelves) { state.data.shelves.collections() }.collectAsState(null)
  val counts = shelves?.find {
    it.collection.kind == collection.kind && it.collection.id == collection.id
  }
  val library = state.data.library
  val covers by
    remember(library, collection.kind, collection.id) {
        library.recentlyAddedInCollection(collection.kind, collection.id, DESCRIPTION_COVERS)
      }
      .collectAsState(emptyList())
  val names = rememberPlatformNames(state)
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.l)) {
    ShelfHeading(collection.name, counts?.games ?: collection.romCount, counts?.onDevice)
    if (collection.description.isNotBlank()) {
      Text(collection.description, role = TextRole.Body, maxLines = 2)
    }
    CoverMosaic(
      covers.map { coverArt(it, platformName(it, names)) },
      Design.metrics.mosaicCoverHeight,
      Modifier.weight(1f),
      rows = 3,
    )
    ShelfTouchButtons(
      state,
      openTab = LibraryTab.Collections,
      shelfKey = LibraryShelf.OfCollection(collection).key,
      title = collection.name,
      choices = rememberOpenWithChoices(state, collection),
    )
  }
}

/** A platform's or collection's name, over how many [games] it has and how many are [onDevice]. */
@Composable
private fun ShelfHeading(title: String, games: Int?, onDevice: Int?) {
  Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
    Text(title, Modifier.semantics { heading() }, role = TextRole.LowerTitle, maxLines = 2)
    val facts = listOfNotNull(games?.let(::gameCount), onDevice?.let(::onDeviceCount))
    if (facts.isNotEmpty()) Text(facts.joinToString(" · "), role = TextRole.Facts)
  }
}

/**
 * Open, which opens the shelf with [shelfKey] on [openTab] as the Library does, and Open with for
 * each of [choices]. Several choices each take their platform's name, under a heading.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShelfTouchButtons(
  state: AppState,
  openTab: LibraryTab,
  shelfKey: String,
  title: String,
  choices: List<OpenWithChoice>?,
) {
  fun open() {
    // Opened from Home, Back on it comes back Home.
    val from = if (state.place == Place.Home) OpenedFrom.Home else OpenedFrom.Tab
    state.openShelf(openTab, shelfKey, from)
  }
  fun openWith(choice: OpenWithChoice) = state.navigator.push(Screen.OpenWith(choice.scope, title))
  val single = choices?.singleOrNull()
  Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
    if (choices != null && choices.size > 1) {
      Text("Open with", role = TextRole.ShelfTitle)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalArrangement = Arrangement.spacedBy(Space.s),
      ) {
        for (choice in choices) TouchButton(choice.platform, { openWith(choice) })
      }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      TouchButton("Open", ::open, Modifier.weight(1f), primary = true, tag = "touch:open")
      if (single != null) {
        TouchButton("Open with", { openWith(single) }, Modifier.weight(1f), tag = "touch:open-with")
      }
    }
  }
}
