package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How a focused item shows its focus: it rises toward the viewer. */
enum class Lift {
  /** It doesn't move; something inside it lifts instead, such as a tile's cover. */
  None,

  /** A cover or a tile: it rises and grows a little, with a deep shadow. */
  Object,

  /** A button: it rises a little, with the shadow. */
  Button,

  /** A row, or anything without a fill of its own: a raised surface appears under it. */
  Surface,
}

/**
 * Lifts this element while [focused]: it rises with the lift shadow in [shape], easing there and
 * back, and notes it as the item a screen it opens grows from. While [pressed], it sinks a little
 * toward the page, under the finger, and springs back on release.
 */
@Composable
fun Modifier.lift(
  focused: Boolean,
  lift: Lift,
  shape: Shape = Shapes.control,
  pressed: Boolean = false,
): Modifier {
  if (lift == Lift.None) return this
  val progress = liftProgress(focused)
  val press = pressProgress(pressed)
  val reduced = Design.motion.reduced
  // With reduced motion the item doesn't travel: it stands lifted at once, and only its shadow and
  // surface fade in. A press doesn't shrink it either; its shadow still settles.
  val travel = if (reduced) liftTarget(focused) else progress
  val colors = Design.colors
  val surface = if (LocalOnPanel.current) colors.raisedOnPanel else colors.raised
  val (rise, grow) =
    when (lift) {
      Lift.Object -> 8.dp to 0.06f
      Lift.Button -> 4.dp to 0.04f
      else -> 2.dp to 0f
    }
  val sink =
    when (lift) {
      Lift.Object -> 0.04f
      Lift.Button -> 0.03f
      else -> 0.01f
    }
  // Pressed, a lifted item comes most of the way back down, and its shadow tightens with it.
  val shadow = derivedLift(progress, press)
  return this.markFocused(focused)
    .graphicsLayer {
      val p = travel.value * (1f - PressSettle * press.value)
      val s = if (reduced) 0f else sink * press.value
      translationY = -rise.toPx() * p
      scaleX = 1f + grow * travel.value - s
      scaleY = 1f + grow * travel.value - s
    }
    .liftShadow(colors.lift, shape, shadow)
    .then(
      if (lift == Lift.Surface) {
        // A row has no fill of its own, so a press shows the surface it would lift on.
        Modifier.drawBehind {
          val p = maxOf(progress.value, PressSurface * press.value)
          if (p > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), surface, p)
        }
      } else {
        Modifier
      },
    )
}

/** How far a press has come: 1 while [pressed], arriving quickly and leaving as a lift settles. */
@Composable
internal fun pressProgress(pressed: Boolean): State<Float> =
  animateFloatAsState(
    if (pressed) 1f else 0f,
    if (pressed) Design.motion.arrive(Durations.Press) else Design.motion.leave(Durations.Lift),
  )

/** A lift's [progress] under a [press], which brings it most of the way back down. */
@Composable
private fun derivedLift(progress: State<Float>, press: State<Float>): State<Float> =
  remember(progress, press) {
    derivedStateOf { progress.value * (1f - PressSettle * press.value) }
  }

/** How much of its lift a pressed item gives up. */
private const val PressSettle = 0.6f

/** How much of its surface a pressed row shows, of a focused row's. */
private const val PressSurface = 0.6f

/**
 * How far a lift has come: 1 while [focused], easing there as it lifts and as it settles. With
 * reduced motion, a short fade.
 */
@Composable
internal fun liftProgress(focused: Boolean): State<Float> =
  animateFloatAsState(if (focused) 1f else 0f, Design.motion.arrive(Durations.Lift))

/** Where a lift is headed: 1 while [focused]. */
@Composable
private fun liftTarget(focused: Boolean): State<Float> =
  rememberUpdatedState(if (focused) 1f else 0f)

/** The lift shadow in [shape], showing as much as [progress]. */
internal fun Modifier.liftShadow(
  shadow: LiftShadow,
  shape: Shape,
  progress: State<Float>? = null,
): Modifier =
  listOf(shadow.far, shadow.near).fold(this) { modifier, layer ->
    modifier.dropShadow(shape) {
      radius = layer.blur.dp.toPx()
      spread = layer.spread.dp.toPx()
      offset = androidx.compose.ui.geometry.Offset(0f, layer.y.dp.toPx())
      color = layer.color
      alpha = progress?.value ?: 1f
    }
  }

/** Notes this element as the focused one while [focused], for [Stage.focusOrigin]. */
@Composable
fun Modifier.markFocused(focused: Boolean): Modifier {
  val stage = LocalStage.current ?: return this
  val owner = remember { Any() }
  DisposableEffect(stage, owner, focused) { onDispose { stage.unfocused(owner) } }
  return if (focused) onGloballyPositioned { stage.focused(owner, it) } else this
}

/**
 * A column that scrolls, whose first and last items lift without its edges cutting them off. A
 * scroll clips its content at its edges, which would cut off a lifted end item's rise and shadow.
 * Here the scrolling area reaches as far as the lift's shadow past this element's bounds, into the
 * space around it, with the content padded by as much, so the layout is the same as a plain
 * scroll's. Use it where that space holds nothing to tap, such as a panel's padding.
 */
@Composable
internal fun LiftingScroll(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val state = rememberScrollState()
  val reach = Design.colors.lift.reach
  LiftRoom(reach, reach) {
    Box(
      modifier.liftRoom(state, reach, reach).verticalScroll(state).padding(vertical = reach),
      content = content,
    )
  }
}

/**
 * Brings focused items into view within a scrolling container's own bounds, though its scrolling
 * area reaches [start] and [end] past them for [liftRoom], for the scrolling containers in
 * [content]. Anything inside them gets the [BringIntoViewSpec] there was.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiftRoom(start: Dp, end: Dp, content: @Composable () -> Unit) {
  val outer = LocalBringIntoViewSpec.current
  val density = LocalDensity.current
  val spec =
    remember(outer, density, start, end) {
      with(density) { InsetBringIntoViewSpec(outer, start.toPx(), end.toPx()) }
    }
  CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/**
 * Makes room for a lift at the ends of the scrolling container this comes before: the container
 * reaches [top] and [bottom] past this element's bounds, over what's around it, without changing
 * the layout. The container pads its content by as much, so its items sit where they would, and
 * [LiftRoom] keeps focus scrolling within the bounds. While an end is scrolled away, the content is
 * clipped at the bounds as usual; at an end, that end's room shows, and only a lift draws in it.
 */
internal fun Modifier.liftRoom(state: ScrollableState, top: Dp, bottom: Dp): Modifier =
  drawWithContent {
    val sides = maxOf(top, bottom).toPx()
    val clipTop = if (state.canScrollBackward) 0f else -top.toPx()
    val clipBottom = size.height + if (state.canScrollForward) 0f else bottom.toPx()
    // Wide enough for the shadow at the sides, which the scroll doesn't clip.
    clipRect(-sides, clipTop, size.width + sides, clipBottom) {
      this@drawWithContent.drawContent()
    }
  }
  .layout { measurable, constraints ->
    val topPx = top.roundToPx()
    val extra = topPx + bottom.roundToPx()
    val maxHeight =
      if (constraints.hasBoundedHeight) constraints.maxHeight + extra else Constraints.Infinity
    val placeable =
      measurable.measure(
        constraints.copy(minHeight = constraints.minHeight + extra, maxHeight = maxHeight),
      )
    layout(placeable.width, placeable.height - extra) { placeable.place(0, -topPx) }
  }

/** [inner], for a container whose own bounds are [start] and [end] in from its scrolling area. */
@OptIn(ExperimentalFoundationApi::class)
private class InsetBringIntoViewSpec(
  private val inner: BringIntoViewSpec,
  private val start: Float,
  private val end: Float,
) : BringIntoViewSpec {
  @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
  override val scrollAnimationSpec: AnimationSpec<Float>
    get() = inner.scrollAnimationSpec

  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
    inner.calculateScrollDistance(offset - start, size, containerSize - start - end)
}
