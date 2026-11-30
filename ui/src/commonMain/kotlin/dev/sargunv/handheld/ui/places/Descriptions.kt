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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.CoverMosaic
import dev.sargunv.handheld.ui.design.CoverSlot
import dev.sargunv.handheld.ui.design.CoverStrip
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.PlaceholderText
import dev.sargunv.handheld.ui.design.PlaceholderTouchButton
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.downloads.downloadFailedLabel
import dev.sargunv.handheld.ui.library.LibraryShelf
import dev.sargunv.handheld.ui.library.OpenedFrom
import dev.sargunv.handheld.ui.library.progress
import kotlin.time.Clock

// The lower screen's descriptions of the focused item, which Home and the Library share. Each
// fills the lower screen's page, inside its LowerPage, and its touch buttons sit at the bottom.
// Each draws a Description, which is all of one item, keyed by that item, so nothing of the last
// item, such as its cover's image, carries over. A part not read yet holds its place.

/**
 * The lower screen's [description] of the focused item: a game, a platform or a collection, with
 * its touch shortcuts. It draws nothing for [Description.None].
 */
@Composable
fun Description(state: AppState, description: Description) {
  when (description) {
    is Description.OfGame -> key(description.game.key) { GameDescription(state, description) }
    is Description.OfPlatform ->
      key(description.platform.id) { PlatformDescription(state, description) }
    is Description.OfCollection ->
      key(description.collection.kind, description.collection.id) {
        CollectionDescription(state, description)
      }
    Description.None -> Unit
  }
}

/**
 * A game on the lower screen: its cover, title and facts, where it is, the player's record with it,
 * its full summary, which touch scrolls, then what the screen [adds], and touch shortcuts to Play
 * or Download it and to its Game page.
 */
@Composable
fun GameDescription(
  state: AppState,
  description: Description.OfGame,
  adds: @Composable ColumnScope.() -> Unit = {},
) {
  val (game, platform, status, record) = description
  val now = remember(record) { Clock.System.now() }
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.l)) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
      CoverSlot(
        coverArt(game, platform, large = true),
        Design.metrics.lowerCoverHeight,
        mark = status?.let { coverMark(game, it) },
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(game.title, Modifier.semantics { heading() }, role = TextRole.Title, maxLines = 3)
        Column {
          Text(gameFacts(game, platform), role = TextRole.Body, quiet = true)
          genreLine(game)?.let { Text(it, role = TextRole.Body, quiet = true) }
          if (game is LocalGame) {
            Text(
              NOT_ON_SERVER,
              Modifier.testTag("game:not-on-server"),
              role = TextRole.Body,
              quiet = true,
            )
          }
        }
        if (status != null) Text(statusLabel(status), role = TextRole.Body, quiet = true)
        else PlaceholderText(TextRole.Body)
        if (record != null) {
          Column {
            for (line in recordLines(record, now)) Text(line, role = TextRole.Body, quiet = true)
          }
        } else {
          PlaceholderText(TextRole.Body)
        }
      }
    }
    // The full summary, which touch scrolls when it runs long.
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
      (game as? Rom)?.summary?.takeIf { it.isNotBlank() }?.let { Text(it, role = TextRole.Body) }
    }
    adds()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      if (status == null) {
        PlaceholderTouchButton(Modifier.weight(1f))
      } else {
        touchPrimary(game, status)?.let { (label, action) ->
          TouchButton(
            label,
            { action(state) },
            Modifier.weight(1f),
            primary = true,
            tag = "touch:primary",
          )
        }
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
  status: RomStatus,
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
    is RomStatus.Downloading -> null
  }

/**
 * A platform on the lower screen, in its hardware's tone: its name, how many games it has and how
 * many are on the device, a strip of its newest covers, and touch shortcuts to open its games and
 * to choose the app they open in.
 */
@Composable
fun PlatformDescription(state: AppState, description: Description.OfPlatform) {
  val platform = description.platform
  val counts = description.shelf
  PlatformTone(platform.slug)
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.l)) {
    ShelfHeading(platform.name, counts?.games, counts?.onDevice)
    CoverStrip(description.covers, Design.metrics.shelfCoverHeight)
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
fun CollectionDescription(state: AppState, description: Description.OfCollection) {
  val collection = description.collection
  val counts = description.shelf
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.l)) {
    ShelfHeading(collection.name, counts?.games ?: collection.romCount, counts?.onDevice)
    if (collection.description.isNotBlank()) {
      Text(collection.description, role = TextRole.Body, maxLines = 2)
    }
    CoverMosaic(
      description.covers,
      Design.metrics.mosaicCoverHeight,
      Modifier.weight(1f),
      rows = 3,
    )
    ShelfTouchButtons(
      state,
      openTab = LibraryTab.Collections,
      shelfKey = LibraryShelf.OfCollection(collection).key,
      title = collection.name,
      choices = counts?.let { openWithChoices(collection, it.platforms) },
    )
  }
}

/** A platform's or collection's name, over how many [games] it has and how many are [onDevice]. */
@Composable
private fun ShelfHeading(title: String, games: Int?, onDevice: Int?) {
  Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
    Text(title, Modifier.semantics { heading() }, role = TextRole.Display, maxLines = 2)
    if (games != null && onDevice != null) {
      Text(shelfFacts(games, onDevice), role = TextRole.Body, quiet = true)
    } else {
      PlaceholderText(TextRole.Body)
    }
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
      Text("Open with", role = TextRole.Small, quiet = true)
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
