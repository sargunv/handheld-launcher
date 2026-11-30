package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How a touch control shows a press: a faint wash of the color its content is drawn in, over it in
 * [shape], which arrives under the finger and fades as a lift settles. A quick tap still shows it
 * whole before it fades.
 *
 * @param onInk for a control filled with ink, such as a primary button, washed with its text's
 *   color.
 */
@Composable
internal fun pressWash(shape: Shape = Shapes.control, onInk: Boolean = false): Indication {
  val colors = Design.colors
  return PressWash(shape, if (onInk) colors.onInk else colors.ink)
}

private data class PressWash(val shape: Shape, val color: Color) : IndicationNodeFactory {
  override fun create(interactionSource: InteractionSource): DelegatableNode =
    PressWashNode(interactionSource, shape, color)
}

private class PressWashNode(
  private val interactionSource: InteractionSource,
  private val shape: Shape,
  private val color: Color,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
  private val strength = Animatable(0f)

  override fun onAttach() {
    coroutineScope.launch {
      val presses = mutableSetOf<PressInteraction.Press>()
      var change: Job? = null
      interactionSource.interactions.collect { interaction ->
        when (interaction) {
          is PressInteraction.Press -> presses += interaction
          is PressInteraction.Release -> presses -= interaction.press
          is PressInteraction.Cancel -> presses -= interaction.press
          else -> return@collect
        }
        val motion = currentValueOf(LocalMotion)
        val arriving = change
        change =
          if (presses.isNotEmpty()) {
            arriving?.cancel()
            launch { strength.animateTo(1f, motion.arrive(Durations.Press)) }
          } else {
            launch {
              // Let the wash arrive first, so a tap shorter than its arrival still shows.
              arriving?.join()
              strength.animateTo(0f, motion.leave(Durations.Lift))
            }
          }
      }
    }
  }

  override fun ContentDrawScope.draw() {
    drawContent()
    val shown = strength.value
    if (shown > 0f) {
      drawOutline(shape.createOutline(size, layoutDirection, this), color, PressWashAlpha * shown)
    }
  }
}

/** How strong a press's wash is, at its fullest. */
private const val PressWashAlpha = 0.1f
