package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * The lower screen's page: its [content] in a column inside the screen's margins, and along its
 * bottom, when there are any, the touch [shortcuts] on a plate of their own, as the upper screen's
 * hints are on theirs. The content passes under the plate. It adds to what the upper screen shows,
 * such as the focused item at more length; the controller never needs a shortcut.
 */
@Composable
fun LowerPage(
  modifier: Modifier = Modifier,
  shortcuts: (@Composable RowScope.() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val margin = Design.metrics.pageMargin
  @Composable
  fun Content(modifier: Modifier, bottom: Dp) {
    CompositionLocalProvider(LocalLowerInset provides LowerInset(margin, LowerTop)) {
      Column(
        modifier.padding(start = margin, end = margin, top = LowerTop, bottom = bottom),
        verticalArrangement = Arrangement.spacedBy(Space.m),
        content = content,
      )
    }
  }
  if (shortcuts == null) {
    // Without a plate, the page can scroll as a whole, as during play.
    Content(modifier.fillMaxSize(), Space.xl)
    return
  }
  Column(modifier.fillMaxSize()) {
    Content(Modifier.fillMaxWidth().weight(1f), Space.m)
    Row(
      Modifier.fillMaxWidth()
        // Over the content, so its shadow falls on that.
        .zIndex(1f)
        .plate(below = true)
        .height(LowerPlateHeight)
        .padding(horizontal = margin),
      horizontalArrangement = Arrangement.spacedBy(Space.m),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // The plate is raised, so a shortcut's fill steps away from it as on a panel.
      CompositionLocalProvider(LocalOnPanel provides true) { shortcuts() }
    }
  }
}

/** How far a [LowerPage]'s content is inset from the screen's sides and its top. */
internal data class LowerInset(val sides: Dp, val top: Dp)

/** The inset of the [LowerPage] around, or none outside one. */
internal val LocalLowerInset = staticCompositionLocalOf { LowerInset(0.dp, 0.dp) }

/**
 * Lays this element out past the [LowerPage]'s margins, to the screen's sides, and with [top], to
 * its top too, for what runs edge to edge, such as a shelf or a band of a platform's tone.
 */
@Composable
internal fun Modifier.bleed(top: Boolean = false): Modifier {
  val inset = LocalLowerInset.current
  return layout { measurable, constraints ->
    val sides = inset.sides.roundToPx()
    val up = if (top) inset.top.roundToPx() else 0
    val width = constraints.maxWidth + sides * 2
    val placeable =
      measurable.measure(
        constraints.copy(
          minWidth = width,
          maxWidth = width,
          maxHeight =
            if (constraints.hasBoundedHeight) constraints.maxHeight + up else Constraints.Infinity,
        ),
      )
    layout(constraints.maxWidth, (placeable.height - up).coerceAtLeast(0)) {
      placeable.place(-sides, -up)
    }
  }
}

/** The space above a [LowerPage]'s content. */
private val LowerTop = Space.xl

/** The plate along the lower screen's bottom, for its touch shortcuts. */
private val LowerPlateHeight = 64.dp
