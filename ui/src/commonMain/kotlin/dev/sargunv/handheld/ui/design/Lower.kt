package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.LayoutScopeMarker
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The lower screen's page: its [content] in a column inside the screen's margins, and along its
 * bottom the plate with the touch [shortcuts], as the upper screen's hints are on theirs. The plate
 * is on every page, with or without shortcuts, so it never comes or goes, and each shortcut sits in
 * its [PlateSlot], at one size, so none moves as focus or the page changes. The content passes
 * under the plate. It adds to what the upper screen shows, such as the focused item at more length;
 * the controller never needs a shortcut.
 *
 * @param plate false during play in another app, where the page has no shortcuts.
 * @param scroll scrolls the content with this state, when it may run longer than the screen, as
 *   during play; a [Modifier.fillLowerPage] inside it takes the room the page shows at once.
 */
@Composable
fun LowerPage(
  modifier: Modifier = Modifier,
  plate: Boolean = true,
  scroll: ScrollState? = null,
  shortcuts: @Composable PlateScope.() -> Unit = {},
  content: @Composable ColumnScope.() -> Unit,
) {
  val margin = Design.metrics.pageMargin
  @Composable
  fun Content(modifier: Modifier, bottom: Dp) {
    CompositionLocalProvider(LocalLowerInset provides LowerInset(margin, LowerTop)) {
      val padding = Modifier.padding(start = margin, end = margin, top = LowerTop, bottom = bottom)
      if (scroll == null) {
        Column(
          modifier.then(padding),
          verticalArrangement = Arrangement.spacedBy(Space.m),
          content = content,
        )
      } else {
        BoxWithConstraints(modifier) {
          CompositionLocalProvider(LocalLowerRoom provides maxHeight - LowerTop - bottom) {
            Column(
              Modifier.fillMaxSize().verticalScroll(scroll).then(padding),
              verticalArrangement = Arrangement.spacedBy(Space.m),
              content = content,
            )
          }
        }
      }
    }
  }
  if (!plate) {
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

/**
 * Where a touch shortcut sits on the [LowerPage]'s plate: one of three slots of one size, side by
 * side. A page gives each of its shortcuts a slot of its own, and keeps it there whatever is
 * focused, leaving a slot empty when its shortcut has nothing to do. The page's main action, such
 * as Play or Open, takes the first.
 */
enum class PlateSlot {
  First,
  Second,
  Third,
}

/**
 * The plate's room for its shortcuts, which only a [TouchButton] fills, each in its [PlateSlot].
 */
@LayoutScopeMarker @Immutable sealed interface PlateScope

private object Plate : PlateScope

/** The plate along the lower screen's bottom, with its touch [shortcuts] in their slots. */
@Composable
private fun LowerPlate(shortcuts: @Composable PlateScope.() -> Unit) {
  val margin = Design.metrics.pageMargin
  Layout(
    content = {
      // The plate is raised, so a shortcut's fill steps away from it as on a panel.
      CompositionLocalProvider(LocalOnPanel provides true) { Plate.shortcuts() }
    },
    modifier =
      Modifier.fillMaxWidth()
        // Over the content, so its shadow falls on that.
        .zIndex(1f)
        .plate(below = true)
        .height(LowerPlateHeight)
        .padding(horizontal = margin),
  ) { measurables, constraints ->
    val gap = Space.m.roundToPx()
    val slots = PlateSlot.entries.size
    val width = ((constraints.maxWidth - gap * (slots - 1)) / slots).coerceAtLeast(0)
    val placeables = measurables.map { measurable ->
      val slot =
        measurable.layoutId as? PlateSlot ?: error("A shortcut on the plate needs a PlateSlot")
      slot to
        measurable.measure(Constraints.fixedWidth(width).copy(maxHeight = constraints.maxHeight))
    }
    layout(constraints.maxWidth, constraints.maxHeight) {
      for ((slot, placeable) in placeables) {
        placeable.place(
          slot.ordinal * (width + gap),
          (constraints.maxHeight - placeable.height) / 2,
        )
      }
    }
  }
}

/**
 * The lower screen's page for the item with [key], which changes as focus does: the last item's
 * contents fade from their slots, then the next one's fade in, while the plate stays still. Content
 * of each [key] is composed afresh, so nothing of the last item shows in the next one's slots.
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
      CompositionLocalProvider(LocalPlateRelay provides relay) {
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

/** How far a [LowerPage]'s content is inset from the screen's sides and its top. */
internal data class LowerInset(val sides: Dp, val top: Dp)

/** The height a scrolling [LowerPage] shows at once, inside its margins. */
private val LocalLowerRoom = staticCompositionLocalOf<Dp?> { null }

/**
 * Makes this element as tall as the scrolling [LowerPage] around it shows at once, inside its
 * margins, so scrolling to it shows it whole, as for a manual's page. Outside one, it changes
 * nothing.
 */
@Composable
fun Modifier.fillLowerPage(): Modifier = LocalLowerRoom.current?.let { height(it) } ?: this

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
