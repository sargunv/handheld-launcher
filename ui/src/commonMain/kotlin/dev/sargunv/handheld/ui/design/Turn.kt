package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.dp
import kotlin.math.sign

/**
 * Content that turns from one [target] to the next, as a page's tabs do: the old content slides a
 * little out the way the press went and fades, and the new one arrives from the other side. [order]
 * tells which way: a target of higher order arrives from the end, as R's does. Targets of the same
 * order change at once. Content of each [key] is composed afresh.
 *
 * Content that goes [into] a deeper page instead, as a shelf's games open from its tile, grows from
 * the focused item as the page under it recedes; going back to a shallower order reverses it.
 *
 * The old content goes as a picture of how it last looked, so it shows nothing of the new state and
 * can't take focus or touch. Plates don't turn: a [HintBar] in the content stays still over it,
 * saying what the buttons do in the content arriving.
 */
@Composable
fun <T> Turning(
  target: T,
  order: (T) -> Int,
  modifier: Modifier = Modifier,
  key: (T) -> Any? = { it },
  into: Boolean = false,
  content: @Composable (T) -> Unit,
) {
  val motion = Design.motion
  val stage = LocalStage.current
  val ghosts = rememberGhosts()
  val progress = remember { Animatable(1f) }
  val state = remember { TurnState(key(target), order(target)) }
  val targetKey = key(target)
  // Noted while composing, so the frame that first draws the new content draws the old one's
  // picture beside it. The focused item is still the one that opened a deeper page.
  state.update(targetKey, order(target)) { stage?.focusOrigin ?: TransformOrigin.Center }
  val turn = state.turns
  val way = state.way
  val origin = state.origin
  SideEffect { ghosts.turn(turn, keep = way != 0) }
  val millis =
    when {
      !into -> Durations.Turn
      way > 0 -> Durations.Open
      else -> Durations.Close
    }
  LaunchedEffect(turn) {
    if (turn == 0 || ghosts.ghost == null) return@LaunchedEffect
    progress.snapTo(0f)
    progress.animateTo(
      1f,
      if (motion.reduced) tween(Motion.ReducedMillis) else tween(millis, easing = Motion.Even),
    )
    ghosts.drop()
  }
  val relay = remember { PlateRelay() }
  Box(
    modifier.drawBehind {
      val ghost = ghosts.ghost ?: return@drawBehind
      val p = progress.value
      val moved = Motion.Arrive.transform(p)
      when {
        motion.reduced -> {
          ghost.alpha = 1f - p
          drawLayer(ghost)
        }
        into -> {
          // The page under recedes, or the page closing shrinks back toward its item.
          ghost.alpha = (1f - p * millis / Durations.Recede).coerceIn(0f, 1f)
          val end = if (way > 0) Recede else GrowFrom
          val pivot = if (way > 0) TransformOrigin.Center else origin
          scale(
            1f + (end - 1f) * moved,
            Offset(pivot.pivotFractionX * size.width, pivot.pivotFractionY * size.height),
          ) {
            drawLayer(ghost)
          }
        }
        else -> {
          // The old content fades out in the first half of the turn.
          ghost.alpha = (1f - p * 2f).coerceIn(0f, 1f)
          translate(left = -way * TurnShift.toPx() * moved) { drawLayer(ghost) }
        }
      }
    },
  ) {
    Box(
      Modifier.fillMaxSize()
        .graphicsLayer {
          if (ghosts.ghost == null) return@graphicsLayer
          val p = progress.value
          val moved = Motion.Arrive.transform(p)
          alpha = p
          when {
            motion.reduced -> Unit
            into -> {
              val start = if (way > 0) GrowFrom else Recede
              scaleX = start + (1f - start) * moved
              scaleY = scaleX
              transformOrigin = if (way > 0) origin else TransformOrigin.Center
            }
            else -> translationX = way * TurnShift.toPx() * (1f - moved)
          }
        }
        .recordInto(ghosts),
    ) {
      CompositionLocalProvider(LocalPlateRelay provides relay) {
        key(targetKey) { content(target) }
      }
    }
    relay.Plate(this)
  }
}

/** How large a deeper page starts as it grows from its item, and the page under it ends. */
private const val GrowFrom = 0.9f
private const val Recede = 0.97f

/** Which content a [Turning] shows, and which way it last turned. Read only while composing. */
private class TurnState(private var shown: Any?, private var order: Int) {
  var way = 0
    private set

  var turns = 0
    private set

  /** Where the deeper page of the last turn grew from, or shrinks back to. */
  var origin = TransformOrigin.Center
    private set

  private val origins = mutableMapOf<Int, TransformOrigin>()

  fun update(key: Any?, order: Int, focusOrigin: () -> TransformOrigin) {
    if (key == shown) return
    way = (order - this.order).sign
    origin =
      if (way > 0) focusOrigin().also { origins[order] = it }
      else origins.remove(this.order) ?: TransformOrigin.Center
    shown = key
    this.order = order
    turns++
  }
}

/** How far turning content slides. */
private val TurnShift = 32.dp

/**
 * The picture of content as it last drew, [live], kept as a [ghost] once the content changes, to
 * show the old content leaving. Each turn starts a new picture.
 */
@Stable
internal class Ghosts(private val graphics: GraphicsContext) {
  var live: GraphicsLayer = graphics.createGraphicsLayer()
    private set

  var ghost: GraphicsLayer? by mutableStateOf(null)
    private set

  private var turned = 0

  /** Keeps the last picture as the ghost on a new [turn], if [keep]; otherwise drops it. */
  fun turn(turn: Int, keep: Boolean) {
    if (turn == turned) return
    turned = turn
    drop()
    if (keep) ghost = live else graphics.releaseGraphicsLayer(live)
    live = graphics.createGraphicsLayer()
  }

  fun drop() {
    ghost?.let(graphics::releaseGraphicsLayer)
    ghost = null
  }

  fun release() {
    drop()
    graphics.releaseGraphicsLayer(live)
  }
}

@Composable
internal fun rememberGhosts(): Ghosts {
  val graphics = LocalGraphicsContext.current
  val ghosts = remember(graphics) { Ghosts(graphics) }
  DisposableEffect(ghosts) { onDispose { ghosts.release() } }
  return ghosts
}

/** Draws this element's content through [ghosts]' live picture, so it can stay as a ghost. */
internal fun Modifier.recordInto(ghosts: Ghosts): Modifier = drawWithContent {
  val layer = ghosts.live
  layer.record { this@drawWithContent.drawContent() }
  drawLayer(layer)
}

/**
 * Where a plate in changing content, such as a [HintBar] in a [Turning]'s, hands over what it
 * draws, so the plate stays still while the content changes under it.
 */
@Stable
internal class PlateRelay {
  private var plate by mutableStateOf<Held?>(null)
  private var holder: Any? = null

  /** What a [Hold] handed over as it last composed. */
  private class Held(val content: @Composable BoxScope.() -> Unit)

  /**
   * Has the relay draw [content] while this is composed. It hands it over as it composes, so the
   * relay, composed after the content, draws the plate that goes with the content in the same
   * frame. It hands it over again each time it composes, since the content may be the same lambda
   * with new values in it, which the relay, in another composition such as a pager's page's, isn't
   * told of.
   */
  @NonSkippableComposable
  @Composable
  fun Hold(content: @Composable BoxScope.() -> Unit) {
    val owner = remember { Any() }
    holder = owner
    plate = Held(content)
    DisposableEffect(owner) {
      onDispose {
        // The content that took over may already have handed over its own plate.
        if (holder === owner) {
          holder = null
          plate = null
        }
      }
    }
  }

  /** Draws the plate held, along the bottom of [scope]. */
  @Composable
  fun Plate(scope: BoxScope) {
    val held = plate ?: return
    CompositionLocalProvider(LocalPlateRelay provides null) {
      Box(with(scope) { Modifier.align(Alignment.BottomCenter) }) {
        key(held) { held.content(this) }
      }
    }
  }
}

/** The relay of the changing content being drawn, if any. */
internal val LocalPlateRelay = staticCompositionLocalOf<PlateRelay?> { null }
