package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.sargunv.handheld.ui.focus.LocalFocusScopes
import dev.sargunv.handheld.ui.focus.isDialogOpen
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.buttonFor
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The plate along the top of a page with tabs, over its content, which passes under it and is cut
 * at its edge. It holds the page's rows of [Tabs], one under another: the places, then the page's
 * own tabs, if it has any.
 */
@Composable
fun TabPlate(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(
    modifier
      .fillMaxWidth()
      // Over the content after it, so its shadow falls on that.
      .zIndex(1f)
      .plate(below = false)
      .padding(horizontal = Design.metrics.pageMargin),
    content = content,
  )
}

/** Which row of a [TabPlate] some [Tabs] are, which sets their size. */
enum class TabTier {
  /** The top-level places, which L2 and R2 switch: a compact row along the top. */
  Places,

  /** The page's own tabs, or its neighbors, which L and R switch. */
  Page,
}

/**
 * A row of tabs on a [TabPlate], which the buttons for [previous] and [next] switch, stopping at
 * the ends. The buttons are pinned to the row's ends, and the labels scroll between them with the
 * [selected] one always in the middle, in ink with a mark under it, and the rest quiet. Every label
 * is the same size and weight, so nothing moves with a label's width: on a switch, the labels slide
 * along under the mark, which stays in the middle and takes the new label's width. A button with
 * nothing to switch to fades. A tap on a tab selects it.
 *
 * @param badge a small count beside a tab's label, by its index, such as a queue's, which takes no
 *   room in the row.
 * @param description what accessibility services say for a tab, by its index, in place of its
 *   label, such as one that says what its badge counts.
 * @param tabModifier applies to each tab by its index, such as a test tag.
 */
@Composable
fun Tabs(
  tabs: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  tier: TabTier = TabTier.Page,
  previous: Action = Action.PreviousShelf,
  next: Action = Action.NextShelf,
  badge: (Int) -> String? = { null },
  description: (Int) -> String? = { null },
  tabModifier: (Int) -> Modifier = { Modifier },
) {
  Row(
    modifier.fillMaxWidth().height(tier.height()),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    StepGlyph(previous, enabled = selected > 0)
    Spacer(Modifier.width(Space.m))
    TabStrip(
      tabs,
      selected,
      onSelect,
      tier.role,
      badge,
      description,
      tabModifier,
      Modifier.weight(1f),
    )
    Spacer(Modifier.width(Space.m))
    StepGlyph(next, enabled = selected < tabs.lastIndex)
  }
}

@Composable
private fun TabTier.height(): Dp {
  val short = Design.metrics.isShort
  return when (this) {
    TabTier.Places -> if (short) 34.dp else 38.dp
    TabTier.Page -> if (short) 40.dp else 44.dp
  }
}

private val TabTier.role: TextRole
  get() =
    when (this) {
      TabTier.Places -> TextRole.Small
      TabTier.Page -> TextRole.Item
    }

/**
 * The labels of [Tabs], in a strip that scrolls to keep the [selected] one in its middle, and fades
 * at its ends, where the labels pass out of sight.
 */
@Composable
private fun TabStrip(
  tabs: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  role: TextRole,
  badge: (Int) -> String?,
  description: (Int) -> String?,
  tabModifier: (Int) -> Modifier,
  modifier: Modifier,
) {
  val colors = Design.colors
  val motion = Design.motion
  // Behind a dialog, a screen reader can reach the tabs but not press them.
  val active = LocalFocusScopes.current?.isDialogOpen != true
  // Where the strip is, as the index of the tab in its middle: between two tabs while it slides.
  val at = remember { Animatable(selected.toFloat()) }
  LaunchedEffect(selected) {
    if (motion.reduced) at.snapTo(selected.toFloat())
    else at.animateTo(selected.toFloat(), motion.arrive(Durations.Turn))
  }
  val gap = Space.xl
  val fade = StripFade
  Layout(
    content = {
      Box(Modifier.background(colors.ink, Shapes.pill))
      tabs.forEachIndexed { index, tab ->
        val nearness = (1f - abs(at.value - index)).coerceIn(0f, 1f)
        val said = description(index)
        TabLabel(
          tab,
          badge(index),
          role,
          lerp(colors.quiet, colors.ink, nearness),
          tabModifier(index)
            .semantics {
              this.selected = index == selected
              if (said != null) contentDescription = said
            }
            .then(if (active) Modifier.touchOnly(Role.Tab) { onSelect(index) } else Modifier),
          hideLabel = said != null,
        )
      }
    },
    modifier =
      modifier
        .clipToBounds()
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
          drawContent()
          val edge = (fade.toPx() / size.width).coerceAtMost(0.5f)
          drawRect(
            Brush.horizontalGradient(
              0f to Color.Transparent,
              edge to Color.Black,
              1f - edge to Color.Black,
              1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
          )
        },
  ) { measurables, constraints ->
    val loose = Constraints(maxHeight = constraints.maxHeight)
    val labels = measurables.drop(1).map { it.measure(loose) }
    val spacing = gap.roundToPx()
    val starts = IntArray(labels.size)
    var x = 0
    labels.forEachIndexed { index, label ->
      starts[index] = x
      x += label.width + spacing
    }
    fun centerOf(index: Int) = starts[index] + labels[index].width / 2f
    // The strip's place and the mark's width, between the two tabs it's sliding between.
    val position = at.value.coerceIn(0f, labels.lastIndex.coerceAtLeast(0).toFloat())
    val low = floor(position).toInt().coerceAtLeast(0)
    val high = ceil(position).toInt().coerceAtMost(labels.lastIndex).coerceAtLeast(0)
    val t = position - low
    val width = constraints.maxWidth
    val height = labels.maxOfOrNull { it.height } ?: 0
    val center = if (labels.isEmpty()) 0f else centerOf(low) + (centerOf(high) - centerOf(low)) * t
    val markWidth =
      if (labels.isEmpty()) 0
      else (labels[low].width + (labels[high].width - labels[low].width) * t).roundToInt()
    val markHeight = MarkHeight.roundToPx()
    val mark = measurables[0].measure(Constraints.fixed(markWidth, markHeight))
    // The row's whole height, so the mark under the labels isn't cut off.
    val stripHeight =
      if (constraints.hasBoundedHeight) constraints.maxHeight
      else height + (MarkGap + MarkHeight).roundToPx() * 2
    layout(width, stripHeight) {
      val shift = width / 2f - center
      // The labels sit in the middle, in line with the buttons, and the mark just under them.
      val top = (stripHeight - height) / 2
      labels.forEachIndexed { index, label ->
        label.place((starts[index] + shift).roundToInt(), top)
      }
      mark.place((width - markWidth) / 2, top + height + MarkGap.roundToPx())
    }
  }
}

/** A tab's [label], and its [badge], if any, raised beside it, out of the row's way. */
@Composable
private fun TabLabel(
  label: String,
  badge: String?,
  role: TextRole,
  color: Color,
  modifier: Modifier,
  hideLabel: Boolean,
) {
  val quiet = if (hideLabel) Modifier.clearAndSetSemantics {} else Modifier
  Layout(
    content = {
      Text(label, quiet, role = role, color = color, maxLines = 1)
      if (badge != null) {
        Text(
          badge,
          Modifier.clearAndSetSemantics {},
          role = TextRole.Small,
          quiet = true,
          maxLines = 1,
        )
      }
    },
    modifier = modifier,
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val text = measurables[0].measure(loose)
    val count = measurables.getOrNull(1)?.measure(loose)
    layout(text.width, text.height) {
      text.place(0, 0)
      count?.place(text.width + Space.xxs.roundToPx(), -Space.xxs.roundToPx())
    }
  }
}

/** The button that steps along some [Tabs], faded where there's nothing to step to. */
@Composable
private fun StepGlyph(action: Action, enabled: Boolean) {
  val button = buttonFor(action) ?: return
  ButtonGlyph(button, Modifier.alpha(if (enabled) 1f else SpentGlyph).clearAndSetSemantics {})
}

/** The height of the mark under the selected tab, and the space between them. */
private val MarkHeight = 2.dp
private val MarkGap = Space.xs

/** How far in from a strip's ends its labels fade out. */
private val StripFade = 28.dp

/** How much of its color a button with nothing to step to keeps. */
private const val SpentGlyph = 0.35f
