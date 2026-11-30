package dev.sargunv.handheld.ui.design

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.TransformOrigin

/**
 * How things move: one easing for what arrives, which decelerates into place, and one for what
 * leaves, which accelerates away. Nothing bounces, and nothing moves on its own: an idle screen is
 * still. With [reduced] motion, as the system's setting asks, nothing travels: every movement is a
 * short cross-fade instead.
 */
@Immutable
class Motion internal constructor(val reduced: Boolean) {
  /** A change that arrives over [millis], after [delay]; with reduced motion, a short fade. */
  fun <T> arrive(millis: Int, delay: Int = 0): FiniteAnimationSpec<T> =
    if (reduced) tween(ReducedMillis, easing = Linear) else tween(millis, delay, Arrive)

  /** A change that leaves over [millis], after [delay]; with reduced motion, a short fade. */
  fun <T> leave(millis: Int, delay: Int = 0): FiniteAnimationSpec<T> =
    if (reduced) tween(ReducedMillis, easing = Linear) else tween(millis, delay, Leave)

  /** A movement over [millis]; with reduced motion it doesn't travel, and lands at once. */
  fun <T> travel(millis: Int, delay: Int = 0, easing: Easing = Arrive): FiniteAnimationSpec<T> =
    if (reduced) snap() else tween(millis, delay, easing)

  companion object {
    /** Arriving: decelerates into place, `cubic-bezier(.2, 0, 0, 1)`. */
    val Arrive: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Leaving: accelerates away. */
    val Leave: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    /** Evenly, for fades. */
    val Even: Easing = Easing { it }

    private val Linear = Even

    /** How long every movement's cross-fade takes with reduced motion. */
    const val ReducedMillis = 120

    internal val Full = Motion(reduced = false)
    internal val Reduced = Motion(reduced = true)
  }
}

/** How long each motion takes, in milliseconds. */
internal object Durations {
  /** A focused item lifting off its shelf, and settling back. */
  const val Lift = 160

  /** An item sinking under a finger. */
  const val Press = 70

  /** The focused item's label leaving. */
  const val LabelOut = 60

  /** The next label arriving, after [LabelDelay]. */
  const val LabelIn = 120
  const val LabelDelay = 40

  /** A shelf scrolling to keep focus in view. */
  const val Scroll = 220

  /** A page opening from the item that opened it. */
  const val Open = 280

  /** A page closing back into its item. */
  const val Close = 240

  /** The page under an opening one fading away. */
  const val Recede = 110

  /** Content turning to the next, as a menu's to its submenu's. */
  const val Turn = 220

  /** A tab's page sliding across to the next tab's. */
  const val Page = 280

  /** The lower screen's contents leaving their slots, and the next ones arriving. */
  const val SlotOut = 60
  const val SlotIn = 160

  /** A menu growing from the item it's for, and the scrim under it. */
  const val Menu = 180
  const val Scrim = 140

  /** A side panel sliding in. */
  const val Panel = 220

  /** A screen's tint easing to a platform's tone. */
  const val Tone = 600

  /** A game starting: the cover lifting as the screen darkens. */
  const val Launch = 520
}

/** The motion of the [DesignScreen] being drawn. */
internal val LocalMotion = staticCompositionLocalOf { Motion.Full }

/** The motion of the screen being drawn: full, or reduced as the system asks. */
val Design.motion: Motion
  @Composable @ReadOnlyComposable get() = LocalMotion.current

/** Whether the system asks for reduced motion, as Android does with animations removed. */
@Composable internal expect fun systemReducesMotion(): Boolean

/**
 * A page opening: it grows into place from [origin], where the item that opened it was, and fades
 * in around it, as the page it covers recedes and fades. Brief, so it shows where the player went
 * without making them wait. Things move decelerating; they fade evenly, since an eased fade would
 * show the page almost at once.
 */
fun Motion.openScreen(origin: TransformOrigin = TransformOrigin.Center): ContentTransform {
  if (reduced) return crossFade()
  return (fadeIn(tween(Durations.Open - 60, 30, Even)) +
    scaleIn(tween(Durations.Open, easing = Arrive), 0.9f, origin)) togetherWith
    (fadeOut(tween(Durations.Recede, easing = Even)) +
      scaleOut(tween(Durations.Open, easing = Arrive), 0.97f))
}

/**
 * A page closing, [openScreen] reversed: it shrinks back toward [origin], the item that opened it,
 * and fades, as the page under it comes forward.
 */
fun Motion.closeScreen(origin: TransformOrigin = TransformOrigin.Center): ContentTransform {
  if (reduced) return crossFade()
  return (fadeIn(tween(Durations.Close - 40, 40, Even)) +
    scaleIn(tween(Durations.Close, easing = Arrive), 0.97f)) togetherWith
    (fadeOut(tween(Durations.Recede, easing = Even)) +
      scaleOut(tween(Durations.Close, easing = Arrive), 0.9f, origin))
}

/** One thing fading into another, as every movement does with reduced motion. */
internal fun crossFade(): ContentTransform =
  fadeIn(tween(Motion.ReducedMillis)) togetherWith fadeOut(tween(Motion.ReducedMillis))

/** Nothing moving, for a change that shows at once. */
internal fun noTransform(): ContentTransform = EnterTransition.None togetherWith ExitTransition.None

/**
 * A selection moving within one control, such as a tab's mark sliding to the next tab: as long as a
 * tab's content takes to turn, and eased as arriving.
 */
internal fun <T> Motion.switchSpec(): FiniteAnimationSpec<T> = arrive(Durations.Turn)

private val Arrive = Motion.Arrive
private val Leave = Motion.Leave
private val Even = Motion.Even
