package dev.sargunv.handheld.ui.manual

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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

/** The ROM [romId], once it's read from the library. */
@Composable
private fun rememberRom(state: AppState, romId: Long): Rom? {
  val rom by produceState<Rom?>(null, romId) { value = state.data.library.rom(romId) }
  return rom
}

/**
 * A game's manual, from its menu: a [ManualReader] under the game's title and the page it's at.
 * Left and right, or the shoulder buttons, turn the pages, confirm zooms to the page's width and
 * back, and up and down scroll a zoomed page. It opens where the manual was left.
 */
@Composable
internal fun ManualScreen(state: AppState, screen: Screen.Manual) {
  val rom = rememberRom(state, screen.romId)
  val reader = state.manualReader(screen.romId)
  val scope = rememberCoroutineScope()
  val step = with(LocalDensity.current) { (Space.xxl * 3).toPx() }
  FocusScope(
    Modifier.fillMaxSize().testTag("manual").onAction { action ->
      when (action) {
        Action.Left,
        Action.PreviousShelf -> reader.previous()
        Action.Right,
        Action.NextShelf -> reader.next()
        Action.Confirm -> reader.toggleZoom()
        Action.Up -> scope.launch { reader.scroll(-step) }
        Action.Down -> scope.launch { reader.scroll(step) }
        else -> return@onAction false
      }
      true
    },
  ) {
    Column(Modifier.fillMaxSize()) {
      PageHeader(
        screen.title,
        status = reader.position,
        statusModifier = Modifier.testTag("manual:position"),
      )
      val margin = Design.metrics.pageMargin
      if (rom != null) {
        ManualReader(
          state,
          rom,
          reader,
          Modifier.fillMaxWidth().weight(1f).padding(horizontal = margin, vertical = Space.m),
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
          add(Hint(Action.Search, "Search"))
          add(Hint(Action.Back, "Back"))
        },
      )
    }
  }
}

/** The lower screen while a manual is open: the game, the page, and buttons to turn it by touch. */
@Composable
internal fun ColumnScope.ManualSecondary(state: AppState, screen: Screen.Manual) {
  val reader = state.manualReader(screen.romId)
  Text(screen.title, Modifier.semantics { heading() }, role = TextRole.LowerTitle, maxLines = 2)
  Text(reader.position?.let { "Manual · Page $it" } ?: "Manual", role = TextRole.Facts)
  Spacer(Modifier.weight(1f))
  if (reader.isOpen) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      TouchButton("Previous", { reader.previous() }, Modifier.weight(1f), tag = "manual:previous")
      TouchButton("Zoom", { reader.toggleZoom() }, Modifier.weight(1f))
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
