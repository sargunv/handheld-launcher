package dev.sargunv.handheld.ui.design

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/**
 * Where the pages that open from items show, so an item can fly from its place on one page to its
 * place on the next as the page opens, such as a cover from its shelf to the game's page, and back
 * as it closes. [content] shows the pages, each inside a [PageVisibility].
 */
@Composable
fun FlightLayer(
  modifier: Modifier = Modifier,
  content: @Composable (SharedTransitionScope) -> Unit,
) {
  SharedTransitionLayout(modifier) {
    CompositionLocalProvider(LocalFlights provides this) { content(this) }
  }
}

/** Shows [content], a page of a [FlightLayer], which comes and goes in [scope]'s transition. */
@Composable
fun PageVisibility(scope: AnimatedVisibilityScope?, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalPageVisibility provides scope, content = content)
}

/** The item that flies to a page it opens: its key on its page, and its title. */
@Immutable internal data class Flight(val key: String, val title: String)

/**
 * Makes this element fly between pages as the one with the same [key] on the other page: from its
 * place on the page closing to its place on the page opening, over [millis]. Outside a
 * [FlightLayer], without a key, or with reduced motion, it stays in its page, which fades.
 */
@Composable
internal fun Modifier.flight(key: String?, millis: Int): Modifier {
  val flights = LocalFlights.current ?: return this
  val page = LocalPageVisibility.current ?: return this
  if (key == null || Design.motion.reduced) return this
  return with(flights) {
    sharedElement(
        rememberSharedContentState(FlightKey(key)),
        page,
        boundsTransform = BoundsTransform { _, _ -> tween(millis, easing = Motion.Arrive) },
      )
      .scaledToFlight()
  }
}

/**
 * Scales this element to the size it's flying at. In flight, it's given exactly that size, which an
 * element that sizes itself, as a cover does from its height, would otherwise ignore, jumping to
 * its own size where the flight starts.
 */
private fun Modifier.scaledToFlight(): Modifier = layout { measurable, constraints ->
  if (!constraints.hasFixedWidth || !constraints.hasFixedHeight) {
    val placeable = measurable.measure(constraints)
    return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
  val placeable = measurable.measure(Constraints())
  layout(constraints.maxWidth, constraints.maxHeight) {
    placeable.placeWithLayer(0, 0) {
      transformOrigin = TransformOrigin(0f, 0f)
      scaleX = constraints.maxWidth / placeable.width.coerceAtLeast(1).toFloat()
      scaleY = constraints.maxHeight / placeable.height.coerceAtLeast(1).toFloat()
    }
  }
}

/**
 * Notes [flight] as the item a page opened now would fly from, while [focused], for
 * [Stage.focusFlight].
 */
@Composable
internal fun FlightSource(flight: Flight, focused: Boolean) {
  val stage = LocalStage.current ?: return
  DisposableEffect(stage, flight, focused) {
    if (focused) stage.focusFlight = flight
    onDispose { if (stage.focusFlight == flight) stage.focusFlight = null }
  }
}

/** Tells flights apart from other shared elements. */
private data class FlightKey(val key: String)

private val LocalFlights = staticCompositionLocalOf<SharedTransitionScope?> { null }

private val LocalPageVisibility = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }
