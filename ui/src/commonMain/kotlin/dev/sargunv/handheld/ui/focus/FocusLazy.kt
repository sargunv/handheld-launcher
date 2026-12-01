package dev.sargunv.handheld.ui.focus

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Durations
import dev.sargunv.handheld.ui.design.LiftRoom
import dev.sargunv.handheld.ui.design.Motion
import dev.sargunv.handheld.ui.design.liftRoom
import dev.sargunv.handheld.ui.design.motion
import dev.sargunv.handheld.ui.input.LocalActionSender
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * A lazy row of [focusItem]s. Focus stays in view with room to spare, comes back to the item that
 * had it when it re-enters the row, and doesn't leave through the row's ends. When a swipe leaves
 * the focused item off screen, focus moves to the nearest item showing whole.
 */
@Composable
fun FocusLazyRow(
  modifier: Modifier = Modifier,
  state: LazyListState = rememberLazyListState(),
  contentPadding: PaddingValues = PaddingValues(0.dp),
  horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
  verticalAlignment: Alignment.Vertical = Alignment.Top,
  content: LazyListScope.() -> Unit,
) {
  // A row's padding at its sides, the page's margin, leaves its covers room to lift.
  FocusList(
    SideWalls,
    state,
    vertical = false,
    drags = listOf(state.interactionSource),
    itemsMargin = RowItemsMargin,
  ) { listModifier ->
    LazyRow(
      modifier = modifier.then(listModifier),
      state = state,
      contentPadding = contentPadding,
      horizontalArrangement = horizontalArrangement,
      verticalAlignment = verticalAlignment,
      content = content,
    )
  }
}

/**
 * A lazy column of [focusItem]s or [FocusLazyRow]s. Focus stays in view with room to spare and
 * comes back to the item that had it when it re-enters the column. By default focus can leave
 * through either end, toward whatever sits above or below. When a swipe leaves the focused item off
 * screen, focus moves to the nearest item showing whole.
 *
 * @param scrollbarDrags the drags of the column's scrollbar, if it has one, which focus follows as
 *   it follows a swipe.
 */
@Composable
fun FocusLazyColumn(
  modifier: Modifier = Modifier,
  state: LazyListState = rememberLazyListState(),
  contentPadding: PaddingValues = PaddingValues(0.dp),
  verticalArrangement: Arrangement.Vertical = Arrangement.Top,
  walls: Set<FocusDirection> = emptySet(),
  scrollbarDrags: InteractionSource? = null,
  content: LazyListScope.() -> Unit,
) {
  val reach = Design.colors.lift.reach
  FocusList(
    walls,
    state,
    vertical = true,
    drags = listOfNotNull(state.interactionSource, scrollbarDrags),
    top = reach,
    bottom = reach,
  ) { listModifier ->
    LazyColumn(
      modifier = modifier.then(listModifier),
      state = state,
      contentPadding = contentPadding.plusVertical(reach, reach),
      verticalArrangement = verticalArrangement,
      content = content,
    )
  }
}

/**
 * A lazy vertical grid of [focusItem]s. Focus stays in view with room to spare and comes back to
 * the item that had it when it re-enters the grid. Like a row, its sides are walls; focus can leave
 * through the top and bottom. Focus doesn't wrap from the end of one line to the next. When a swipe
 * leaves the focused item off screen, focus moves to the nearest item showing whole.
 */
@Composable
fun FocusLazyVerticalGrid(
  columns: GridCells,
  modifier: Modifier = Modifier,
  state: LazyGridState = rememberLazyGridState(),
  contentPadding: PaddingValues = PaddingValues(0.dp),
  verticalArrangement: Arrangement.Vertical = Arrangement.Top,
  horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
  content: LazyGridScope.() -> Unit,
) {
  // Room below only: a grid's top padding leaves its covers room to rise, and above it may be
  // something to tap, such as tabs.
  val reach = Design.colors.lift.reach
  FocusList(
    SideWalls,
    state,
    vertical = true,
    drags = listOf(state.interactionSource),
    bottom = reach,
  ) { listModifier ->
    LazyVerticalGrid(
      columns = columns,
      modifier = modifier.then(listModifier),
      state = state,
      contentPadding = contentPadding.plusVertical(0.dp, reach),
      verticalArrangement = verticalArrangement,
      horizontalArrangement = horizontalArrangement,
      content = content,
    )
  }
}

private val SideWalls = setOf(FocusDirection.Left, FocusDirection.Right)

/** How many items' room a row keeps between focus and its ends before it scrolls. */
private const val RowItemsMargin = 1.5f

/**
 * Focus memory and comfortable scrolling for a lazy [list] with [state], whose ends have [top] and
 * [bottom] room for a lift: see [liftRoom]. The list pads its content by as much. When a swipe or a
 * drag in [drags] that scrolled the list, [vertical] or not, comes to rest, focus moves from an
 * item it left off screen to the nearest one showing whole.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FocusList(
  walls: Set<FocusDirection>,
  state: ScrollableState,
  vertical: Boolean,
  drags: List<InteractionSource>,
  top: Dp = 0.dp,
  bottom: Dp = 0.dp,
  itemsMargin: Float? = null,
  list: @Composable (Modifier) -> Unit,
) {
  val scroll = Design.motion.travel<Float>(Durations.Scroll)
  val sender = LocalActionSender.current
  val bringIntoView =
    remember(itemsMargin, scroll, sender) {
      ComfortableBringIntoViewSpec(itemsMargin, scroll) { sender?.touched == true }
    }
  val saved = rememberSaveable { mutableStateOf<String?>(null) }
  val scope = LocalFocusScope.current
  val memory = remember(saved, scope) { FocusMemory(saved) { scope?.isRecording ?: true } }
  // The list as a spot in the list around it, if any, such as a row of covers in a column.
  val outer = LocalFocusMemory.current
  val self = remember(memory, vertical) { FocusSpot(memory.group, memory, vertical) }
  val focus = remember { FocusHeld() }
  DisposableEffect(outer, self) {
    outer?.place(self)
    onDispose { outer?.unplace(self) }
  }
  LaunchedEffect(state, drags, memory, self) {
    awaitSwipesAtRest(state, drags) {
      if (focus.held) {
        // A swipe is a touch, and the item focus lands on shows whole, so it stays where it is.
        sender?.touched = true
        self.focusShowingNear(memory.focusedSpot, forward = state.lastScrolledForward)
      }
    }
  }
  val listModifier =
    Modifier.onPlaced { self.coordinates = it }
      .onFocusChanged {
        focus.held = it.hasFocus
        if (it.hasFocus) outer?.focusedSpot = self
      }
      .focusRequester(memory.group)
      .focusProperties {
        onEnter = {
          // Moving in from a neighbor returns to the remembered item. A request for a specific
          // item (a tap, or a scope restoring focus) goes where it asked.
          if (requestedFocusDirection != FocusDirection.Enter) memory.focusRemembered()
        }
        onExit = { if (requestedFocusDirection in walls) cancelFocusChange() }
      }
      .focusGroup()
      .let { if (top > 0.dp || bottom > 0.dp) it.liftRoom(state, top, bottom) else it }
  CompositionLocalProvider(
    LocalFocusMemory provides memory,
    LocalBringIntoViewSpec provides bringIntoView,
  ) {
    LiftRoom(top, bottom) { list(listModifier) }
  }
}

/** Whether focus is in a list. */
private class FocusHeld {
  var held = false
}

/**
 * Calls [atRest] each time [state] stops scrolling after a drag in [drags], such as a swipe and the
 * fling after it, but not after a scroll of its own, such as one that brings focus into view.
 */
private suspend fun awaitSwipesAtRest(
  state: ScrollableState,
  drags: List<InteractionSource>,
  atRest: () -> Unit,
) = coroutineScope {
  val held = mutableIntStateOf(0)
  var swiped = false
  for (source in drags) {
    launch {
      val started = mutableSetOf<DragInteraction.Start>()
      source.interactions.collect {
        when (it) {
          is DragInteraction.Start -> {
            started += it
            swiped = true
          }
          is DragInteraction.Stop -> started -= it.start
          is DragInteraction.Cancel -> started -= it.start
        }
        held.intValue = started.size
      }
    }
  }
  snapshotFlow { held.intValue == 0 && !state.isScrollInProgress }
    .collect { resting ->
      if (resting && swiped) {
        swiped = false
        atRest()
      }
    }
}

/**
 * Where something focus can land on in a list is: an item, or a list inside it, with its [inner]
 * memory, which scrolls [vertical]ly or not.
 */
internal class FocusSpot(
  val requester: FocusRequester,
  val inner: FocusMemory? = null,
  val vertical: Boolean = true,
) {
  var coordinates: LayoutCoordinates? = null

  /** Where it is on the screen, whether or not it shows, or null while it isn't placed. */
  fun bounds(): Rect? {
    val coordinates = coordinates?.takeIf { it.isAttached } ?: return null
    return coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
  }

  /** The focused item in it: itself, or the focused item of the list it is. */
  val focusedItem: FocusSpot
    get() = inner?.focusedSpot?.focusedItem ?: this
}

/**
 * For a list spot: unless [focused] shows whole in the list, focuses the item, or the list inside,
 * nearest it that does. Without a place to measure from, it's the first showing whole when the list
 * last scrolled [forward], and the last otherwise. Returns whether it moved focus.
 */
private fun FocusSpot.focusShowingNear(focused: FocusSpot?, forward: Boolean): Boolean {
  val viewport = bounds() ?: return false
  val memory = inner ?: return false
  val at = focused?.bounds()
  if (at != null && viewport.showsWhole(at, vertical)) return false
  val from = focused?.focusedItem?.bounds()
  return memory.focusShowing(viewport, vertical, from, forward)
}

/**
 * Focuses the item showing whole in [viewport], along its axis, [vertical] or not, nearest [from]:
 * nearest along the axis first, then across it. Without [from], it's the first one when [forward],
 * and the last otherwise. A list inside focuses its own item nearest [from].
 */
private fun FocusMemory.focusShowing(
  viewport: Rect,
  vertical: Boolean,
  from: Rect?,
  forward: Boolean,
): Boolean {
  val showing = placed.mapNotNull { spot ->
    spot.bounds()?.takeIf { viewport.showsWhole(it, vertical) }?.let { spot to it }
  }
  if (showing.isEmpty()) return false
  fun Rect.along() = if (vertical) center.y else center.x
  fun Rect.across() = if (vertical) center.x else center.y
  val (target, _) =
    when {
      from != null ->
        showing.minWith(
          compareBy(
            { abs(it.second.along() - from.along()) },
            { abs(it.second.across() - from.across()) },
          ),
        )
      forward -> showing.minBy { it.second.along() }
      else -> showing.maxBy { it.second.along() }
    }
  val inner = target.inner ?: return target.requester.requestFocus()
  val innerViewport = target.bounds() ?: return false
  return inner.focusShowing(innerViewport, target.vertical, from, forward) ||
    inner.focusRemembered() ||
    target.requester.requestFocus()
}

/**
 * Whether [item] lies wholly inside this along the axis, [vertical] or not, give or take a pixel.
 */
private fun Rect.showsWhole(item: Rect, vertical: Boolean): Boolean =
  if (vertical) item.top >= top - 1f && item.bottom <= bottom + 1f
  else item.left >= left - 1f && item.right <= right + 1f

/** This padding, with [top] and [bottom] added. */
private fun PaddingValues.plusVertical(top: Dp, bottom: Dp): PaddingValues {
  val base = this
  return object : PaddingValues {
    override fun calculateTopPadding() = base.calculateTopPadding() + top

    override fun calculateBottomPadding() = base.calculateBottomPadding() + bottom

    override fun calculateLeftPadding(layoutDirection: LayoutDirection) =
      base.calculateLeftPadding(layoutDirection)

    override fun calculateRightPadding(layoutDirection: LayoutDirection) =
      base.calculateRightPadding(layoutDirection)
  }
}

/**
 * Scrolls a focused item into view with a margin of a fifth of the viewport on each side, or of
 * [itemsMargin] items when given, as a row of covers keeps, so the neighbors it leads to are
 * already showing and the list moves only when focus nears an end. The list's own bounds still
 * apply, so the first and last items sit at the ends. An item larger than the viewport stays put
 * while it covers the viewport, and otherwise scrolls only until it does. The scroll runs as
 * [animation], and a new target, as when a direction is held, takes over the running scroll rather
 * than waiting for it. While [touched], as when a tap focused the item, there's no margin: an item
 * showing whole stays where it is, under the finger, and one cut off scrolls only until it shows.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class ComfortableBringIntoViewSpec(
  private val itemsMargin: Float? = null,
  private val animation: AnimationSpec<Float> = tween(Durations.Scroll, easing = Motion.Arrive),
  private val touched: () -> Boolean = { false },
) : BringIntoViewSpec {
  @Suppress("OVERRIDE_DEPRECATION")
  override val scrollAnimationSpec: AnimationSpec<Float>
    get() = animation

  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
    if (size > containerSize) {
      val trailing = offset + size - containerSize
      return when {
        offset > 0 -> offset
        trailing < 0 -> trailing
        else -> 0f
      }
    }
    val wanted =
      when {
        touched() -> 0f
        itemsMargin != null -> size * itemsMargin
        else -> containerSize * MARGIN_FRACTION
      }
    val margin = minOf(wanted, ((containerSize - size) / 2).coerceAtLeast(0f))
    val leading = offset - margin
    val trailing = offset + size - (containerSize - margin)
    return when {
      leading < 0 -> leading
      trailing > 0 -> trailing
      else -> 0f
    }
  }

  private companion object {
    const val MARGIN_FRACTION = 0.2f
  }
}
