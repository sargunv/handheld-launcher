package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.hypot
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The game starting, the one big moment: while [starting], the game's cover lifts toward the player
 * as the screen darkens from its edges in onto it, then the game takes over. It runs beside the
 * launch, never before it. If the screen still shows once it has run, as while a launch gets a core
 * or asks about a save, the dark eases back so what the screen says can be read. When the player
 * comes back to the app, or [starting] ends, the screen lifts back to light.
 *
 * Place one on a screen whose games start; a game already under way when it first shows doesn't
 * start the moment.
 */
@Composable
fun GameStart(starting: Boolean) {
  val stage = LocalStage.current ?: return
  val motion = Design.motion
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val seen = remember { Seen() }
  LaunchedEffect(starting) {
    val shown = !seen.before
    seen.before = true
    if (!starting) {
      stage.launch.lift(motion)
      return@LaunchedEffect
    }
    // A game already under way when this first shows, as on coming back to it, has started.
    if (shown) return@LaunchedEffect
    val moves = stage.focusMoves
    coroutineScope {
      val moment = launch {
        stage.launch.start(motion)
        // The screen still shows: ease back, so what it says reads.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
          delay(HoldMillis.toLong())
          if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) stage.launch.ease(motion)
        }
      }
      // Whatever asks the player something on the way, such as which save to keep, takes focus,
      // and the dark lifts so it reads.
      snapshotFlow { stage.focusMoves }.first { it != moves }
      moment.cancel()
      stage.launch.lift(motion)
    }
  }
  // Coming back to the app from the game lifts the dark, though the launch may still be syncing.
  LaunchedEffect(lifecycle) {
    snapshotFlow { stage.launch.dark.value > 0f }
      .collectLatest { dark ->
        if (!dark) return@collectLatest
        lifecycle.currentStateFlow.first { !it.isAtLeast(Lifecycle.State.STARTED) }
        lifecycle.currentStateFlow.filter { it.isAtLeast(Lifecycle.State.RESUMED) }.first()
        stage.launch.lift(motion)
      }
  }
}

/** Whether a [GameStart] has seen its first value. */
private class Seen {
  var before = false
}

/** How far the game starting has come, on a [Stage]: its cover's lift, and the dark around it. */
@Stable
internal class LaunchState {
  /** How far the cover has lifted toward the player, from 0 to 1. */
  val lift = Animatable(0f)

  /** How dark the screen is around the cover, from 0 to 1. */
  val dark = Animatable(0f)

  /** Where the cover is on the screen, which the dark closes in on, or null. */
  var focus by mutableStateOf<Offset?>(null)

  suspend fun start(motion: Motion) {
    coroutineScope {
      launch {
        lift.animateTo(1f, motion.travel(Durations.Launch, easing = Motion.Arrive))
      }
      dark.animateTo(
        1f,
        if (motion.reduced) tween(Motion.ReducedMillis) else tween(Durations.Launch, easing = Ramp),
      )
    }
  }

  suspend fun ease(motion: Motion) {
    dark.animateTo(EasedDark, motion.leave(Durations.Close))
  }

  suspend fun lift(motion: Motion) {
    coroutineScope {
      launch { lift.animateTo(0f, motion.travel(Durations.Close)) }
      dark.animateTo(0f, motion.arrive(Durations.Close))
    }
  }
}

/**
 * Lifts a game's cover toward the player as its game starts, and has the dark close in on it, while
 * [subject]: the cover on a game's page, or the focused one on a shelf.
 */
@Composable
internal fun Modifier.launchLift(subject: Boolean): Modifier {
  val stage = LocalStage.current ?: return this
  if (!subject) return this
  val launch = stage.launch
  return onGloballyPositioned { coordinates ->
    val root = stage.root?.takeIf { it.isAttached } ?: return@onGloballyPositioned
    launch.focus = root.localPositionOf(coordinates, coordinates.size.center.toOffset())
  }
    .graphicsLayer {
      val p = launch.lift.value
      scaleX = 1f + LaunchGrow * p
      scaleY = scaleX
      translationY = -LaunchRise.toPx() * p
    }
}

/**
 * The dark of a game starting, over the whole screen: it closes in from the screen's edges onto the
 * cover, leaving a pool of light around it.
 */
@Composable
internal fun LaunchShade(stage: Stage) {
  val launch = stage.launch
  Box(
    Modifier.fillMaxSize().drawBehind {
      val d = launch.dark.value
      if (d <= 0f) return@drawBehind
      val focus = launch.focus ?: Offset(size.width / 2, size.height / 2)
      // From the cover to the screen's farthest corner.
      val far =
        maxOf(
          hypot(focus.x, focus.y),
          hypot(size.width - focus.x, focus.y),
          hypot(focus.x, size.height - focus.y),
          hypot(size.width - focus.x, size.height - focus.y),
        )
      // The light around the cover narrows as the dark comes in from the edges.
      val pool = 1f - 0.7f * d
      drawRect(
        Brush.radialGradient(
          0f to Color.Black.copy(alpha = 0.2f * d),
          pool * 0.5f to Color.Black.copy(alpha = 0.6f * d),
          pool to Color.Black.copy(alpha = 0.92f * d),
          1f to Color.Black.copy(alpha = d),
          center = focus,
          radius = far,
        ),
      )
    },
  )
}

/** How much the cover grows, and how far it rises, as it lifts toward the player. */
private const val LaunchGrow = 0.1f
private val LaunchRise = 14.dp

/** How dark the screen stays while it still shows a launch under way. */
private const val EasedDark = 0.45f

/** How long the dark holds before easing back, when the screen still shows. */
private const val HoldMillis = 900

/** The dark comes in slowly, then gathers. */
private val Ramp = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)
