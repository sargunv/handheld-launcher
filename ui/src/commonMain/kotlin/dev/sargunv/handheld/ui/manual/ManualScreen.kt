package dev.sargunv.handheld.ui.manual

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Screen
import kotlinx.coroutines.launch

/** The [ManualReaderState] of ROM [romId]'s manual, which both screens share. */
internal fun AppState.manualReader(romId: Long): ManualReaderState =
  manualReaders.getOrPut(GameKey.Romm(romId)) { ManualReaderState() }

/** ROM [romId]'s manual, at the place both screens share, once the ROM is read from the library. */
@Composable
private fun rememberManual(state: AppState, romId: Long): GameManual? {
  val rom by produceState<Rom?>(null, romId) { value = state.data.library.rom(romId) }
  val reader = state.manualReader(romId)
  return remember(rom, reader) { rom?.let { GameManual(state.data.manuals, it, reader) } }
}

/**
 * A game's manual, from its menu: a [ManualPage] that opens where the manual was left. Y opens
 * search, and Back leaves it.
 */
@Composable
internal fun ManualScreen(state: AppState, screen: Screen.Manual) {
  ManualPage(
    screen.title,
    rememberManual(state, screen.romId),
    state.manualReader(screen.romId),
    Modifier.testTag("manual"),
    hints = listOf(Hint(Action.Search, "Search"), Hint(Action.Back, "Back")),
  )
}

/**
 * A manual read with the controller, filling the screen: a [ManualReader] under [title] and the
 * page it's at. Left and right, or the shoulder buttons, turn the pages, confirm zooms to the
 * page's width and back, and up and down scroll a zoomed page. Until [manual] is known, it waits on
 * [reader], the manual's place.
 *
 * @param hints the screen's own hints, after the manual's, such as Back.
 * @param mainMenu ends the hints with the main menu's, for a screen where Start opens it.
 */
@Composable
fun ManualPage(
  title: String,
  manual: GameManual?,
  reader: ManualReaderState,
  modifier: Modifier = Modifier,
  hints: List<Hint> = emptyList(),
  mainMenu: Boolean = true,
) {
  val scope = rememberCoroutineScope()
  val step = with(LocalDensity.current) { (Space.xxl * 3).toPx() }
  // This screen's reader's own, which up and down scroll while the page is zoomed.
  val scroll = rememberScrollState()
  fun scrollBy(pixels: Float) {
    if (reader.zoomed) scope.launch { scroll.animateScrollBy(pixels) }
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
    Column(Modifier.fillMaxSize()) {
      PageHeader(
        title,
        status = reader.position,
        statusModifier = Modifier.testTag("manual:position"),
      )
      val margin = Design.metrics.pageMargin
      if (manual != null) {
        ManualReader(
          manual,
          Modifier.fillMaxWidth().weight(1f).padding(horizontal = margin, vertical = Space.m),
          scroll = scroll,
        )
      } else {
        Spacer(Modifier.weight(1f))
      }
      HintBar(
        buildList {
          if (reader.isOpen) {
            add(Hint(Action.NextShelf, "Page"))
            add(Hint(Action.Confirm, if (reader.zoomed) "Fit page" else "Zoom"))
            if (reader.zoomed) add(Hint(Action.Down, "Scroll", axis = true))
          }
          addAll(hints)
        },
        mainMenu = mainMenu,
      )
    }
  }
}

/**
 * The lower screen while a manual is open: the game and the page, the next page beside the one
 * above, as in an open book, which a tap turns to, and buttons to turn and zoom by touch.
 */
@Composable
internal fun ColumnScope.ManualSecondary(state: AppState, screen: Screen.Manual) {
  val manual = rememberManual(state, screen.romId)
  val reader = state.manualReader(screen.romId)
  Text(screen.title, Modifier.semantics { heading() }, role = TextRole.LowerTitle, maxLines = 2)
  Text(reader.position?.let { "Manual · Page $it" } ?: "Manual", role = TextRole.Facts)
  if (manual != null && reader.isOpen) {
    NextManualPage(manual, Modifier.fillMaxWidth().weight(1f))
  } else {
    Spacer(Modifier.weight(1f))
  }
  if (reader.isOpen) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      TouchButton("Previous", { reader.previous() }, Modifier.weight(1f), tag = "manual:previous")
      TouchButton(
        if (reader.zoomed) "Fit page" else "Zoom",
        { reader.toggleZoom() },
        Modifier.weight(1f),
      )
      TouchButton(
        "Next",
        { reader.next() },
        Modifier.weight(1f),
        primary = true,
        tag = "manual:next",
      )
    }
  }
}
