package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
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

/**
 * The plate along the top inside a platform or a collection: its [title] between its neighbors'
 * names, which L and R step to, and [status] at the end, such as how many games it holds.
 */
@Composable
fun NeighborHeader(
  previous: String?,
  title: String,
  next: String?,
  modifier: Modifier = Modifier,
  status: String? = null,
  titleModifier: Modifier = Modifier,
) {
  TopPlate(modifier) {
    Row(
      Modifier.weight(1f),
      horizontalArrangement = Arrangement.spacedBy(Space.m),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // The neighbors' names give way first when the row is short of room.
      if (previous != null) {
        ShelfGlyph(Action.PreviousShelf)
        Text(
          previous,
          Modifier.weight(1f, fill = false),
          role = TextRole.Item,
          quiet = true,
          maxLines = 1,
        )
        Spacer(Modifier.width(Space.s))
      }
      Text(
        title,
        titleModifier.semantics { heading() },
        role = TextRole.Title,
        maxLines = 1,
      )
      if (next != null) {
        Spacer(Modifier.width(Space.s))
        Text(
          next,
          Modifier.weight(1f, fill = false),
          role = TextRole.Item,
          quiet = true,
          maxLines = 1,
        )
        ShelfGlyph(Action.NextShelf)
      }
    }
    if (status != null) Spacer(Modifier.width(Space.xl))
    Status(status, Modifier)
  }
}

/**
 * A page's tabs on the plate along its top, which L and R switch, with the buttons at either end,
 * and [status] at the plate's end, such as how many games the tab holds. Every label is the same
 * size and weight, so no tab moves as the selection does: the [selected] one is in ink, with a mark
 * under it, and the rest are quiet. On a switch the labels cross-fade and the mark slides to the
 * new tab. A tap on a tab selects it.
 *
 * @param tabModifier applies to each tab by its index, such as a test tag.
 */
@Composable
fun Tabs(
  tabs: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  status: String? = null,
  tabModifier: (Int) -> Modifier = { Modifier },
) {
  val colors = Design.colors
  // Where each tab sits in the row, for the mark to slide between.
  val tabBounds = remember { mutableStateMapOf<Int, Rect>() }
  val markX = remember { Animatable(Float.NaN) }
  val target = tabBounds[selected]?.center?.x
  LaunchedEffect(target) {
    if (target == null) return@LaunchedEffect
    // The mark starts under the selected tab, and slides only when the selection moves.
    if (markX.value.isNaN()) markX.snapTo(target) else markX.animateTo(target, switchSpec())
  }
  TopPlate(modifier) {
    Row(
      Modifier.weight(1f).drawBehind {
        val tab = tabBounds[selected] ?: return@drawBehind
        val x = markX.value.takeUnless { it.isNaN() } ?: tab.center.x
        val width = Space.xl.toPx()
        val height = MarkHeight.toPx()
        drawRoundRect(
          colors.ink,
          topLeft = Offset(x - width / 2, tab.bottom - height),
          size = Size(width, height),
          cornerRadius = CornerRadius(height / 2),
        )
      },
      horizontalArrangement = Arrangement.spacedBy(Space.xl),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ShelfGlyph(Action.PreviousShelf)
      tabs.forEachIndexed { index, tab ->
        val isSelected = index == selected
        val emphasis by animateFloatAsState(if (isSelected) 1f else 0f, switchSpec())
        Box(
          tabModifier(index)
            .onPlaced { tabBounds[index] = it.boundsInParent() }
            .semantics { this.selected = isSelected }
            .touchOnly(Role.Tab) { onSelect(index) }
            // Room under the label for the mark.
            .padding(bottom = Space.xs + MarkHeight),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            tab,
            role = TextRole.Item,
            color = lerp(colors.quiet, colors.ink, emphasis),
            maxLines = 1,
          )
        }
      }
      ShelfGlyph(Action.NextShelf)
    }
    if (status != null) Spacer(Modifier.width(Space.xl))
    Status(status, Modifier)
  }
}

/** The height of the mark under the selected tab. */
private val MarkHeight = 2.dp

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

/** The plate along a page's top, over its content, which passes under it and is cut at its edge. */
@Composable
private fun TopPlate(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
  Row(
    modifier
      .fillMaxWidth()
      // Over the content after it, so its shadow falls on that.
      .zIndex(1f)
      .plate(below = false)
      .height(TopPlateHeight)
      .padding(horizontal = Design.metrics.pageMargin),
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
 * start [status], the sync's state on the pages that show it, the one place it shows. Each screen
 * places one and fills it with what its buttons do there. Start opens the main menu on every page,
 * so no hint says it.
 *
 * @param statusModifier applies to the status, such as a test tag.
 */
@Composable
fun HintBar(
  hints: List<Hint>,
  modifier: Modifier = Modifier,
  status: String? = null,
  statusModifier: Modifier = Modifier,
) {
  Row(
    modifier
      .fillMaxWidth()
      .plate(below = true)
      .padding(horizontal = Design.metrics.pageMargin)
      .height(Design.metrics.hintBarHeight),
    horizontalArrangement = Arrangement.spacedBy(22.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Status(status, statusModifier)
    Spacer(Modifier.weight(1f))
    for (hint in hints) {
      val button = buttonFor(hint.action)
      // The button and what it does make one element for accessibility services.
      Row(
        Modifier.semantics(mergeDescendants = true) {}.testTag("hint:${hint.action.name}"),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (button != null) ButtonGlyph(button, axis = hint.axis)
        Text(hint.label, role = TextRole.Small, quiet = true, maxLines = 1)
      }
    }
  }
}

/** The button that steps between shelves or tabs, which accessibility services skip. */
@Composable
private fun ShelfGlyph(action: Action) {
  val button = buttonFor(action) ?: return
  ButtonGlyph(button, Modifier.clearAndSetSemantics {})
}
