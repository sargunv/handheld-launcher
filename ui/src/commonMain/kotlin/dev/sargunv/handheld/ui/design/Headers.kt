package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.LocalActionSender
import dev.sargunv.handheld.ui.input.buttonFor

/**
 * A page's header: its [title], and at its end the [status] of the sync with the server, the one
 * place that shows it, or another fact about the page.
 *
 * @param titleModifier and [statusModifier] apply to the title and the status, such as test tags.
 */
@Composable
fun PageHeader(
  title: String,
  modifier: Modifier = Modifier,
  status: String? = null,
  titleModifier: Modifier = Modifier,
  statusModifier: Modifier = Modifier,
) {
  HeaderRow(modifier) {
    Text(
      title,
      titleModifier.semantics { heading() },
      role = TextRole.Title,
      maxLines = 1,
    )
    Spacer(Modifier.weight(1f))
    Status(status, statusModifier)
  }
}

/**
 * The name of a page that shows no header, such as Home, for accessibility services, which say it
 * as the page's heading. Nothing draws.
 */
@Composable
fun PageName(title: String, modifier: Modifier = Modifier) {
  Box(
    modifier.semantics {
      heading()
      text = AnnotatedString(title)
    },
  )
}

@Composable
private fun HeaderRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
  val metrics = Design.metrics
  Row(
    modifier
      .fillMaxWidth()
      .padding(start = metrics.pageMargin, end = metrics.pageMargin, top = metrics.pageTop)
      .height(40.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
  )
}

@Composable
private fun Status(status: String?, modifier: Modifier) {
  if (status == null) return
  Text(
    status,
    modifier.semantics { liveRegion = LiveRegionMode.Polite },
    role = TextRole.Small,
    quiet = true,
    maxLines = 1,
  )
}

/**
 * The plate along the bottom edge of the upper screen, which the page's content passes under. It
 * holds the button hints at its end, each naming the button that performs its action, and at its
 * start [facts] about the page, such as how many games a grid holds, then [status], the sync's
 * state on the pages that show it, the one place it shows. Each screen places one and fills it with
 * what its buttons do there. Once signed in, Start goes Home from every page, so no hint says it.
 *
 * @param statusModifier applies to the status, such as a test tag.
 */
@Composable
fun HintBar(
  hints: List<Hint>,
  modifier: Modifier = Modifier,
  facts: String? = null,
  status: String? = null,
  statusModifier: Modifier = Modifier,
) {
  // Inside turning content, the plate stays still over it, and only holds the room here.
  val relay = LocalPlateRelay.current
  if (relay != null) {
    relay.Hold { HintBar(hints, Modifier, facts, status, statusModifier) }
    Spacer(modifier.fillMaxWidth().height(Design.metrics.hintBarHeight))
    return
  }
  val margin = Design.metrics.pageMargin
  Row(
    modifier
      .fillMaxWidth()
      .plate(below = true)
      // The last hint's touch reaches into the margin, so its glyph and label end where they did.
      .padding(start = margin, end = margin - HintBarReach)
      .height(Design.metrics.hintBarHeight),
    horizontalArrangement = Arrangement.spacedBy(HintBarGap),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Status(facts, Modifier.testTag("facts"))
    Status(status, statusModifier)
    Spacer(Modifier.weight(1f))
    // The hints' touches meet between them, so they're as far apart as the bar's other items, and
    // the first one's reaches back into the gap before it, which the bar keeps as it was.
    Row(Modifier.overhang(start = HintBarReach)) {
      HintKeys(hints, Design.metrics.hintBarHeight, HintBarReach)
    }
  }
}

/**
 * The [hints], each the button that performs its action and what it does, side by side, each one
 * element for accessibility services. A finger presses one as it would the button: a tap sends its
 * action where the button's would go, and the glyph shows the button held down meanwhile. Each
 * takes [height], or the height of the row it's in when null, and reaches [reach] past its glyph
 * and label at either side, so a touch needn't land on them.
 *
 * @param enabled whether a tap sends the action now, as while the hints are showing.
 */
@Composable
internal fun HintKeys(hints: List<Hint>, height: Dp?, reach: Dp, enabled: Boolean = true) {
  for (hint in hints) HintKey(hint, height, reach, enabled)
}

@Composable
private fun HintKey(hint: Hint, height: Dp?, reach: Dp, enabled: Boolean) {
  val sender = LocalActionSender.current
  val interactions = remember { MutableInteractionSource() }
  val pressed by interactions.collectIsPressedAsState()
  val button = buttonFor(hint.action)
  Box(
    Modifier.testTag("hint:${hint.action.name}")
      .then(
        if (enabled && sender != null) {
          Modifier.touchOnly(interactionSource = interactions) { sender.send(hint.action) }
        } else {
          Modifier.semantics(mergeDescendants = true) {}
        },
      )
      .then(if (height != null) Modifier.height(height) else Modifier.fillMaxHeight())
      .padding(horizontal = reach - HintWell),
    contentAlignment = Alignment.Center,
  ) {
    Row(
      Modifier.indication(interactions, pressWash())
        .padding(horizontal = HintWell, vertical = Space.xs),
      horizontalArrangement = Arrangement.spacedBy(7.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (button != null) ButtonGlyph(button, axis = hint.axis, pressed = pressed)
      Text(hint.label, role = TextRole.Small, quiet = !pressed, maxLines = 1)
    }
  }
}

/** Lets [start] of this element's own width hang over what comes before it, taking no room. */
private fun Modifier.overhang(start: Dp): Modifier = layout { measurable, constraints ->
  val hang = start.roundToPx()
  val placeable = measurable.measure(constraints.offset(horizontal = hang))
  layout((placeable.width - hang).coerceAtLeast(0), placeable.height) {
    placeable.placeRelative(-hang, 0)
  }
}

/** The space between the hint bar's items. */
private val HintBarGap = 22.dp

/** How far a hint's touch reaches past its glyph and label, half the gap between hints. */
private val HintBarReach = HintBarGap / 2

/** How far a pressed hint's wash reaches past its glyph and label. */
private val HintWell = Space.s
