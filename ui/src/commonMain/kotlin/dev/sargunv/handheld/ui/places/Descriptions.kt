package dev.sargunv.handheld.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.formatSize
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.CoverShelf
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Field
import dev.sargunv.handheld.ui.design.LowerChange
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PlaceholderText
import dev.sargunv.handheld.ui.design.PlaceholderTouchButton
import dev.sargunv.handheld.ui.design.PlateScope
import dev.sargunv.handheld.ui.design.PlateSlot
import dev.sargunv.handheld.ui.design.PlatformBand
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.ScreenSlot
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.library.LibraryShelf
import dev.sargunv.handheld.ui.library.OpenedFrom
import dev.sargunv.handheld.ui.library.progress
import dev.sargunv.handheld.ui.saves.ago
import dev.sargunv.handheld.ui.saves.latestSaveState
import kotlin.time.Clock

// The lower screen's descriptions of the focused item, which Home and the Library share. Each
// draws the whole lower screen, its LowerPage with its touch shortcuts on the plate. Each draws a
// Description, which is all of one item, composed afresh for each item, so nothing of the last
// item carries over. Every part has a slot of fixed size, and a part not read yet holds its place,
// as a screenshot's slot holds the game's cover until it loads, so nothing moves as focus moves or
// as the parts arrive.

/**
 * The lower screen's [description] of the focused item: a game, a platform or a collection, with
 * its touch shortcuts. For [Description.None] the page is empty.
 */
@Composable
fun Description(state: AppState, description: Description) {
  LowerChange(description.itemKey) {
    when (description) {
      is Description.OfGame -> GameDescription(state, description)
      is Description.OfPlatform -> PlatformDescription(state, description)
      is Description.OfCollection -> CollectionDescription(state, description)
      Description.None -> LowerPage {}
    }
  }
}

/** What tells the item a description is of apart from others. */
private val Description.itemKey: Any?
  get() =
    when (this) {
      is Description.OfGame -> game.key
      is Description.OfPlatform -> platform.id
      is Description.OfCollection -> collection.kind to collection.id
      Description.None -> null
    }

/**
 * A game on the lower screen, as the back of its box: a screenshot in a screen slot, and beside it
 * the player's record with it and where it is, then its name and the start of its summary, then
 * what the screen [adds]. Its shortcuts play or download it, and open its Game page.
 */
@Composable
fun GameDescription(
  state: AppState,
  description: Description.OfGame,
  adds: @Composable ColumnScope.() -> Unit = {},
) {
  val (game, platform, status, record) = description
  val now = remember(record) { Clock.System.now() }
  LowerPage(shortcuts = { GameShortcuts(state, game, status) }) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
      ScreenSlot(
        (game as? Rom)?.screenshotUrls?.firstOrNull(),
        coverArt(game, platform),
        Modifier.weight(ScreenShare),
        description = "Screenshot of ${game.title}",
      )
      Column(
        Modifier.weight(1f - ScreenShare),
        verticalArrangement = Arrangement.spacedBy(Space.m),
      ) {
        Field(
          record?.let { it.lastPlayed?.let { at -> ago(at, now).capitalized() } ?: "Never" },
          name = "Last played",
          maxLines = 1,
        )
        Field(record?.let(::latestSaveState), name = "Saves", maxLines = 1)
        val (where, detail) = whereLines(game, status)
        Field(
          detail,
          name = where,
          maxLines = 2,
          valueTag = "game:not-on-server".takeIf { game is LocalGame },
        )
        genreLine(game, count = 2)?.let { Field(it, name = "Genre", maxLines = 2) }
      }
    }
    Spacer(Modifier.height(Space.s))
    Text(game.title, Modifier.semantics { heading() }, role = TextRole.Title, maxLines = 1)
    (game as? Rom)
      ?.summary
      ?.takeIf { it.isNotBlank() }
      ?.let {
        Text(it, role = TextRole.Body, maxLines = SummaryLines)
      }
    adds()
  }
}

/** The share of a game's description's width its screen slot takes. */
private const val ScreenShare = 0.62f

/** How many lines of a game's summary its description shows. */
private const val SummaryLines = 4

/**
 * Where [game] is, by its [status], and the fact that goes with that, such as "On this device" and
 * "24 MB", or "Downloading" and "45%". Both are null while the status isn't known.
 */
private fun whereLines(game: LibraryGame, status: RomStatus?): Pair<String?, String?> {
  val size = formatSize(game.sizeBytes)
  return when (status) {
    null -> null to null
    is RomStatus.OnDevice -> ON_THIS_DEVICE to if (game is LocalGame) NOT_ON_SERVER else size
    RomStatus.NotOnDevice -> "Not on this device" to size
    RomStatus.Queued -> "Queued to download" to size
    is RomStatus.Downloading ->
      "Downloading" to (status.progress?.let { "${(it * 100).toInt()}% of $size" } ?: size)
    is RomStatus.Failed -> "Download failed" to (status.error?.ifBlank { null } ?: size)
  }
}

/** "3 hours ago" as a field's value: "3 hours ago", and "just now" as "Just now". */
private fun String.capitalized() = replaceFirstChar { it.uppercase() }

/**
 * A game's shortcuts: first, play, download, retry or cancel its download for its [status], and
 * second, open its Game page.
 */
@Composable
private fun PlateScope.GameShortcuts(state: AppState, game: LibraryGame, status: RomStatus?) {
  if (status == null) {
    PlaceholderTouchButton(PlateSlot.First)
  } else {
    val primary = touchPrimary(game, status)
    when {
      primary != null -> {
        val (label, action) = primary
        TouchButton(
          PlateSlot.First,
          label,
          { action(state) },
          primary = true,
          tag = "touch:primary",
        )
      }
      game is Rom && status.isUnderway -> CancelDownloadButton(state, game)
    }
  }
  TouchButton(
    PlateSlot.Second,
    "Game page",
    { state.navigator.push(Screen.Game(game.key, game.title)) },
    tag = "touch:game",
  )
}

/**
 * The touch shortcut that cancels [rom]'s download, while it's queued or downloading, in the slot
 * of the one that plays it once it's done. It isn't the page's main action, so it's quiet.
 */
@Composable
internal fun PlateScope.CancelDownloadButton(state: AppState, rom: Rom) {
  TouchButton(
    PlateSlot.First,
    "Cancel download",
    { state.data.downloads.cancel(rom.id) },
    tag = "touch:cancel-download",
  )
}

/** Whether a download of the game with [this] status is queued or under way. */
internal val RomStatus.isUnderway: Boolean
  get() = this == RomStatus.Queued || this is RomStatus.Downloading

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
 * A platform on the lower screen, in its hardware's tone: the hardware large on a band of the tone,
 * its name, how many games it has and how many are on the device, the app they open in, and a shelf
 * of the games on it played lately, or of its newest when none have been. Its shortcuts open its
 * games and choose the app they open in.
 */
@Composable
fun PlatformDescription(state: AppState, description: Description.OfPlatform) {
  val platform = description.platform
  val counts = description.shelf
  PlatformTone(platform.slug)
  LowerPage(
    shortcuts = {
      ShelfShortcuts(
        state,
        openTab = LibraryTab.Platforms,
        shelfKey = LibraryShelf.OfPlatform(platform).key,
        title = platform.name,
        openWith = openWithChoices(platform).single(),
      )
    },
  ) {
    PlatformBand(platform.name, platform.slug, platform.artUrl)
    Spacer(Modifier.height(Space.s))
    Text(platform.name, Modifier.semantics { heading() }, role = TextRole.Display, maxLines = 1)
    Column {
      ShelfCounts(counts?.games, counts?.onDevice)
      Text(
        description.opensIn?.let { "Opens in $it" } ?: "No emulator",
        role = TextRole.Body,
        quiet = true,
        maxLines = 1,
      )
    }
    Spacer(Modifier.weight(1f))
    val played = description.played.isNotEmpty()
    CoverShelf(
      if (played) description.played else description.covers,
      Design.metrics.lowerShelfCoverHeight,
      name = if (played) "Recently played" else "Recently added",
    )
  }
}

/**
 * A collection on the lower screen: a shelf of its newest covers, its name, how many games it has
 * and how many are on the device, what it's about, its platforms and the game in it played last.
 * Its shortcuts open its games, and when they're all on one platform, choose the app they open in.
 */
@Composable
fun CollectionDescription(state: AppState, description: Description.OfCollection) {
  val collection = description.collection
  val counts = description.shelf
  val title = collection.name
  // Open with chooses for one platform's games, so it's here for a collection of one platform's;
  // the collection's menu has it for each platform.
  val single = counts?.let { openWithChoices(collection, it.platforms) }?.singleOrNull()
  val now = remember(description.lastPlayed) { Clock.System.now() }
  LowerPage(
    shortcuts = {
      ShelfShortcuts(
        state,
        openTab = LibraryTab.Collections,
        shelfKey = LibraryShelf.OfCollection(collection).key,
        title = title,
        openWith = single,
      )
    },
  ) {
    CoverShelf(description.covers, Design.metrics.stackHeight)
    Spacer(Modifier.height(Space.s))
    Text(title, Modifier.semantics { heading() }, role = TextRole.Display, maxLines = 1)
    ShelfCounts(counts?.games ?: collection.romCount, counts?.onDevice)
    if (collection.description.isNotBlank()) {
      Text(collection.description, role = TextRole.Body, maxLines = 2)
    }
    Spacer(Modifier.height(Space.xs))
    val platforms = counts?.platforms?.map { it.name }
    Field(
      platforms?.joinToString(", "),
      name = if (platforms?.size == 1) "Platform" else "Platforms",
      maxLines = 2,
    )
    description.lastPlayed?.let { (game, at) ->
      Field("${game.title}, ${ago(at, now)}", name = "Last played", maxLines = 1)
    }
  }
}

/**
 * How many [games] a shelf has and how many are [onDevice], or a quiet line until both are known.
 */
@Composable
private fun ShelfCounts(games: Int?, onDevice: Int?) {
  if (games != null && onDevice != null) {
    Text(shelfFacts(games, onDevice), role = TextRole.Body, quiet = true, maxLines = 1)
  } else {
    PlaceholderText(TextRole.Body)
  }
}

/**
 * Open, which opens the shelf with [shelfKey] on [openTab] as the Library does, and second, Open
 * with for [openWith], when the shelf's games are on one platform.
 */
@Composable
private fun PlateScope.ShelfShortcuts(
  state: AppState,
  openTab: LibraryTab,
  shelfKey: String,
  title: String,
  openWith: OpenWithChoice?,
) {
  fun open() {
    // Opened from Home, Back on it comes back Home.
    val from = if (state.place == Place.Home) OpenedFrom.Home else OpenedFrom.Tab
    state.openShelf(openTab, shelfKey, from)
  }
  TouchButton(PlateSlot.First, "Open", ::open, primary = true, tag = "touch:open")
  if (openWith != null) {
    TouchButton(
      PlateSlot.Second,
      "Open with",
      { state.navigator.push(Screen.OpenWith(openWith.scope, title)) },
      tag = "touch:open-with",
    )
  }
}
