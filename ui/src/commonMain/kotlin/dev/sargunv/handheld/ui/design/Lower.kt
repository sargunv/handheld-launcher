package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The lower screen's page: its [content] in a column inside the screen's margins, and along its
 * bottom, when there are any, the touch [shortcuts] on a plate of their own, as the upper screen's
 * hints are on theirs. The content passes under the plate. It adds to what the upper screen shows,
 * such as the focused item at more length; the controller never needs a shortcut.
 */
@Composable
fun LowerPage(
  modifier: Modifier = Modifier,
  shortcuts: (@Composable RowScope.() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val margin = Design.metrics.pageMargin
  @Composable
  fun Content(modifier: Modifier, bottom: Dp) {
    CompositionLocalProvider(LocalLowerInset provides LowerInset(margin, LowerTop)) {
      Column(
        modifier.padding(start = margin, end = margin, top = LowerTop, bottom = bottom),
        verticalArrangement = Arrangement.spacedBy(Space.m),
        content = content,
      )
    }
  }
  if (shortcuts == null) {
    // Without a plate, the page can scroll as a whole, as during play.
    Content(modifier.fillMaxSize(), Space.xl)
    return
  }
  // While the page changes, its plate stays still, and only holds the room here.
  val relay = LocalPlateRelay.current
  Column(modifier.fillMaxSize()) {
    Content(Modifier.fillMaxWidth().weight(1f), Space.m)
    if (relay != null) {
      relay.Hold { LowerPlate(shortcuts) }
      Spacer(Modifier.fillMaxWidth().height(LowerPlateHeight))
    } else {
      LowerPlate(shortcuts)
    }
  }
}

/** The plate along the lower screen's bottom, with its touch [shortcuts]. */
@Composable
private fun LowerPlate(shortcuts: @Composable RowScope.() -> Unit) {
  Row(
    Modifier.fillMaxWidth()
      // Over the content, so its shadow falls on that.
      .zIndex(1f)
      .plate(below = true)
      .height(LowerPlateHeight)
      .padding(horizontal = Design.metrics.pageMargin),
    horizontalArrangement = Arrangement.spacedBy(Space.m),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // The plate is raised, so a shortcut's fill steps away from it as on a panel.
    CompositionLocalProvider(LocalOnPanel provides true) { shortcuts() }
  }
}

/**
 * The lower screen's page for the item with [key], which changes as focus does: the last item's
 * contents fade from their slots, then the next one's fade in, while the plate stays still. A
 * screenshot stays until the next one has loaded, so a slot is never blank. Content of each [key]
 * is composed afresh.
 */
@Composable
fun LowerChange(key: Any?, content: @Composable () -> Unit) {
  val motion = Design.motion
  val ghosts = rememberGhosts()
  val shown = remember { Animatable(1f) }
  val gone = remember { Animatable(1f) }
  val changes = remember { ChangeCount(key) }
  changes.update(key)
  val change = changes.count
  SideEffect { ghosts.turn(change, keep = true) }
  LaunchedEffect(change) {
    if (change == 0) return@LaunchedEffect
    shown.snapTo(0f)
    gone.snapTo(0f)
    coroutineScope {
      if (motion.reduced) {
        launch { gone.animateTo(1f, tween(Motion.ReducedMillis)) }
        shown.animateTo(1f, tween(Motion.ReducedMillis))
      } else {
        // The next contents start to arrive as the last ones finish going, so no frame is empty.
        launch { gone.animateTo(1f, tween(Durations.SlotOut, easing = Motion.Leave)) }
        shown.animateTo(1f, tween(Durations.SlotIn, Durations.SlotOut - 20, Motion.Even))
      }
    }
    ghosts.drop()
  }
  val relay = remember { PlateRelay() }
  val pictures = remember { HeldPicture() }
  Box(
    Modifier.fillMaxSize().drawBehind {
      val ghost = ghosts.ghost ?: return@drawBehind
      ghost.alpha = 1f - gone.value
      drawLayer(ghost)
    },
  ) {
    Box(
      Modifier.fillMaxSize()
        .graphicsLayer { if (ghosts.ghost != null || shown.value < 1f) alpha = shown.value }
        .recordInto(ghosts),
    ) {
      CompositionLocalProvider(LocalPlateRelay provides relay, LocalHeldPicture provides pictures) {
        key(key) { content() }
      }
    }
    relay.Plate(this)
  }
}

/** How many times the key of a [LowerChange] has changed. Read only while composing. */
private class ChangeCount(private var key: Any?) {
  var count = 0
    private set

  fun update(key: Any?) {
    if (key == this.key) return
    this.key = key
    count++
  }
}

/**
 * The last screenshot a [LowerChange]'s screen slot showed, which the next item's slot shows until
 * its own has loaded.
 */
@Stable
internal class HeldPicture {
  var painter by mutableStateOf<Painter?>(null)
}

internal val LocalHeldPicture = staticCompositionLocalOf<HeldPicture?> { null }

/** How far a [LowerPage]'s content is inset from the screen's sides and its top. */
internal data class LowerInset(val sides: Dp, val top: Dp)

/** The inset of the [LowerPage] around, or none outside one. */
internal val LocalLowerInset = staticCompositionLocalOf { LowerInset(0.dp, 0.dp) }

/**
 * Lays this element out past the [LowerPage]'s margins, to the screen's sides, and with [top], to
 * its top too, for what runs edge to edge, such as a shelf or a band of a platform's tone.
 */
@Composable
internal fun Modifier.bleed(top: Boolean = false): Modifier {
  val inset = LocalLowerInset.current
  return layout { measurable, constraints ->
    val sides = inset.sides.roundToPx()
    val up = if (top) inset.top.roundToPx() else 0
    val width = constraints.maxWidth + sides * 2
    val placeable =
      measurable.measure(
        constraints.copy(
          minWidth = width,
          maxWidth = width,
          maxHeight =
            if (constraints.hasBoundedHeight) constraints.maxHeight + up else Constraints.Infinity,
        ),
      )
    layout(constraints.maxWidth, (placeable.height - up).coerceAtLeast(0)) {
      placeable.place(-sides, -up)
    }
  }
}

/** The space above a [LowerPage]'s content. */
private val LowerTop = Space.xl

/** The plate along the lower screen's bottom, for its touch shortcuts. */
private val LowerPlateHeight = 64.dp
