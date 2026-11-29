package dev.sargunv.handheld.ui.manual

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Cover
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.PageNote
import dev.sargunv.handheld.ui.design.PageTrack
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.dualscreen.LocalHasLowerScreen
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.coverArt
import dev.sargunv.handheld.ui.places.platformName
import dev.sargunv.handheld.ui.places.rememberPlatformNames
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The [ManualReaderState] of ROM [romId]'s manual, which both screens share. */
internal fun AppState.manualReader(romId: Long): ManualReaderState =
  manualReaders.getOrPut(GameKey.Romm(romId)) { ManualReaderState() }

/** ROM [romId], once it's read from the library. */
@Composable
private fun rememberRom(state: AppState, romId: Long): Rom? =
  produceState<Rom?>(null, romId) { value = state.data.library.rom(romId) }.value

/** ROM [romId]'s manual, at the place both screens share, once the ROM is read from the library. */
@Composable
private fun rememberManual(state: AppState, romId: Long): GameManual? {
  val rom = rememberRom(state, romId)
  val reader = state.manualReader(romId)
  return remember(rom, reader) { rom?.let { GameManual(state.data.manuals, it, reader) } }
}

/**
 * A game's manual, from its menu: a [ManualPage] that opens where the manual was left. Y opens
 * search, and Back leaves it. With two screens, the lower one ([ManualSecondary]) says where the
 * page is.
 */
@Composable
internal fun ManualScreen(state: AppState, screen: Screen.Manual) {
  ManualPage(
    rememberManual(state, screen.romId),
    state.manualReader(screen.romId),
    Modifier.testTag("manual"),
    hints = listOf(Hint(Action.Search, "Search"), Hint(Action.Back, "Back")),
  )
}

/**
 * A manual read with the controller, filling the screen with its page and nothing else: a
 * [ManualReader] with no margin, header or hints around it. Left and right, or the shoulder
 * buttons, turn the pages, confirm zooms to the page's width and back, and up and down scroll a
 * zoomed page. Until [manual] is known, it waits on [reader], the manual's place.
 *
 * Where the page is and the buttons that read it show on a [PageNote] over the page, which fades
 * once the player has seen it: as the manual opens, and at each turn too when [noteOnTurn].
 *
 * @param hints the screen's own hints, after the manual's, such as Back.
 * @param mainMenu ends the hints with the main menu's, for a screen where Start opens it.
 * @param noteOnTurn whether each turn shows the note again, which it needn't when a lower screen
 *   says where the page is.
 */
@Composable
fun ManualPage(
  manual: GameManual?,
  reader: ManualReaderState,
  modifier: Modifier = Modifier,
  hints: List<Hint> = emptyList(),
  mainMenu: Boolean = true,
  noteOnTurn: Boolean = !LocalHasLowerScreen.current,
) {
  val scope = rememberCoroutineScope()
  val step = with(LocalDensity.current) { (Space.xxl * 3).toPx() }
  // This screen's reader's own, which up and down scroll while the page is zoomed.
  val scroll = remember { ManualScroll() }
  fun scrollBy(pixels: Float) {
    if (reader.zoomed) scope.launch { scroll.scrollBy(reader.page, pixels) }
  }
  FocusScope(
    modifier.fillMaxSize().onAction { action ->
      when (action) {
        Action.Left,
        Action.PreviousShelf -> reader.previous()
        Action.Right,
        Action.NextShelf -> reader.next()
        Action.Confirm -> reader.toggleZoom()
        Action.Up -> scrollBy(-step)
        Action.Down -> scrollBy(step)
        else -> return@onAction false
      }
      true
    },
  ) {
    Box(Modifier.fillMaxSize()) {
      if (manual != null) ManualReader(manual, scroll = scroll)
      val position = reader.position
      if (position != null) {
        var noted by remember { mutableStateOf(true) }
        LaunchedEffect(if (noteOnTurn) reader.page else Unit, reader.zoomed) {
          noted = true
          delay(NoteFor)
          noted = false
        }
        PageNote(
          position,
          buildList {
            add(Hint(Action.NextShelf, "Page"))
            add(Hint(Action.Confirm, if (reader.zoomed) "Fit page" else "Zoom"))
            if (reader.zoomed) add(Hint(Action.Down, "Scroll", axis = true))
            addAll(hints)
            if (mainMenu) add(Hint(Action.MainMenu, "Main menu"))
          },
          shown = noted,
          Modifier.align(Alignment.BottomCenter).padding(bottom = Space.l),
          positionModifier = Modifier.testTag("manual:note"),
        )
      }
    }
  }
}

/** How long the note stays over the page before it fades. */
private val NoteFor = 3.seconds

/**
 * The lower screen while a manual is open, for reading by touch beside the page above: the game's
 * cover and the page it's at, the booklet's pages along a track to turn to any of them, and buttons
 * to turn and zoom, each showing the controller's button that does the same.
 */
@Composable
internal fun ColumnScope.ManualSecondary(state: AppState, screen: Screen.Manual) {
  val rom = rememberRom(state, screen.romId)
  val names = rememberPlatformNames(state)
  val reader = state.manualReader(screen.romId)
  Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
    if (rom != null) {
      Cover(coverArt(rom, platformName(rom, names), large = true), Design.metrics.lowerCoverHeight)
    }
  }
  Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(Space.m),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      screen.title,
      Modifier.weight(1f).semantics { heading() },
      role = TextRole.ItemTitle,
      maxLines = 1,
    )
    Text(
      reader.position?.let { "Page $it" } ?: "Manual",
      Modifier.testTag("manual:position"),
      role = TextRole.Facts,
    )
  }
  if (reader.isOpen) {
    PageTrack(reader.page, reader.pageCount, reader::turnTo, tag = "manual:track")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      TouchButton(
        "Previous",
        { reader.previous() },
        Modifier.weight(1f),
        hint = Action.PreviousShelf,
        tag = "manual:previous",
      )
      TouchButton(
        if (reader.zoomed) "Fit page" else "Zoom",
        { reader.toggleZoom() },
        Modifier.weight(1f),
        hint = Action.Confirm,
      )
      TouchButton(
        "Next",
        { reader.next() },
        Modifier.weight(1f),
        hint = Action.NextShelf,
        tag = "manual:next",
      )
    }
  }
}
