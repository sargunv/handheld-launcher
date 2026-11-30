package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import dev.sargunv.handheld.ui.focus.touchOnly
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * A screen at rest, such as the lower one beside a game: black, as if it were off, so it doesn't
 * pull the eye or burn in. A [label] shows dim, drifting once across the screen over [drift], so no
 * pixel stays lit; the screen decides how long it shows. A tap anywhere calls [onTap], which
 * accessibility services can press too.
 */
@Composable
fun RestingScreen(
  modifier: Modifier = Modifier,
  label: String? = null,
  drift: Duration = 30.seconds,
  onTap: (() -> Unit)? = null,
) {
  Box(
    modifier
      .fillMaxSize()
      .background(Color.Black)
      .then(if (onTap != null) Modifier.touchOnly(onTap = onTap) else Modifier),
  ) {
    if (label != null) DriftingLabel(label, drift)
  }
}

@Composable
private fun DriftingLabel(label: String, drift: Duration) {
  val progress = remember { Animatable(0f) }
  LaunchedEffect(drift) {
    progress.animateTo(1f, tween(drift.inWholeMilliseconds.toInt(), easing = LinearEasing))
  }
  Text(
    label,
    Modifier.layout { measurable, constraints ->
      val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
      layout(constraints.maxWidth, constraints.maxHeight) {
        // Read while placing, so the drift moves the label without composing again.
        val t = progress.value
        val x = (constraints.maxWidth - placeable.width) * lerp(0.12f, 0.88f, t)
        val y = (constraints.maxHeight - placeable.height) * lerp(0.62f, 0.38f, t)
        placeable.place(x.roundToInt(), y.roundToInt())
      }
    },
    role = TextRole.Small,
    color = Design.colors.onArt.copy(alpha = 0.32f),
    maxLines = 1,
  )
}

/**
 * Dims what this draws while [dimmed], as a screen does when it has been idle for a while, easing
 * there and back.
 */
@Composable
fun Modifier.dimmed(dimmed: Boolean): Modifier {
  val amount by animateFloatAsState(if (dimmed) DimAlpha else 0f, tween(DimMillis))
  return drawWithContent {
    drawContent()
    if (amount > 0f) drawRect(Color.Black, alpha = amount)
  }
}

private fun lerp(start: Float, stop: Float, fraction: Float) = start + (stop - start) * fraction

private const val DimAlpha = 0.7f
private const val DimMillis = 600
