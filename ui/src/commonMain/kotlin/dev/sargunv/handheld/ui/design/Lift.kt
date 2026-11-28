package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp

/** How a focused item shows its focus: it rises toward the viewer, under a soft spotlight. */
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
 * back, and puts the backdrop's spotlight behind it.
 */
@Composable
fun Modifier.lift(focused: Boolean, lift: Lift, shape: Shape = Shapes.control): Modifier {
  if (lift == Lift.None) return this
  val progress =
    animateFloatAsState(
      if (focused) 1f else 0f,
      tween(LiftMillis, easing = FastOutSlowInEasing),
    )
  val colors = Design.colors
  val surface = if (LocalOnPanel.current) colors.raisedOnPanel else colors.raised
  val (rise, grow) =
    when (lift) {
      Lift.Object -> 8.dp to 0.06f
      Lift.Button -> 4.dp to 0.04f
      else -> 2.dp to 0f
    }
  return this.spotlight(focused)
    .graphicsLayer {
      val p = progress.value
      translationY = -rise.toPx() * p
      scaleX = 1f + grow * p
      scaleY = 1f + grow * p
    }
    .liftShadow(colors.lift, shape, progress)
    .then(
      if (lift == Lift.Surface) {
        Modifier.drawBehind {
          val p = progress.value
          if (p > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), surface, p)
        }
      } else {
        Modifier
      },
    )
}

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

/** Puts the backdrop's spotlight behind this element while [focused]. */
@Composable
fun Modifier.spotlight(focused: Boolean): Modifier {
  val lights = LocalLights.current ?: return this
  val owner = remember { Any() }
  DisposableEffect(lights, owner, focused) {
    onDispose { lights.spotOff(owner) }
  }
  return if (focused) onGloballyPositioned { lights.spotOn(owner, it) } else this
}

private const val LiftMillis = 160
