package dev.sargunv.handheld.ui.design

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.TransformOrigin

/**
 * A screen opening: it grows into place from [origin], where the item that opened it was, as the
 * screen it covers fades back. Brief, so it shows where the player went without making them wait.
 */
fun openScreen(origin: TransformOrigin = TransformOrigin.Center): ContentTransform =
  (fadeIn(tween(ArriveMillis, delayMillis = 40)) +
    scaleIn(tween(MoveMillis, easing = FastOutSlowInEasing), 0.92f, origin)) togetherWith
    (fadeOut(tween(LeaveMillis)) + scaleOut(tween(MoveMillis), 1.03f))

/** A screen closing, [openScreen] reversed: it shrinks away as the one under it comes forward. */
fun closeScreen(): ContentTransform =
  (fadeIn(tween(ArriveMillis, delayMillis = 40)) +
    scaleIn(tween(MoveMillis, easing = FastOutSlowInEasing), 1.03f)) togetherWith
    (fadeOut(tween(LeaveMillis)) + scaleOut(tween(MoveMillis), 0.92f))

/**
 * A selection moving within one control, such as a tab's mark sliding to the next tab: quicker than
 * a screen's move, since the player may press again straight away, and eased the same way.
 */
internal fun <T> switchSpec(): FiniteAnimationSpec<T> =
  tween(SwitchMillis, easing = FastOutSlowInEasing)

private const val ArriveMillis = 200
private const val LeaveMillis = 140
private const val MoveMillis = 260
private const val SwitchMillis = 180
