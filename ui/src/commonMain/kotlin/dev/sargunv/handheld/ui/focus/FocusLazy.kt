package dev.sargunv.handheld.ui.focus

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.Durations
import dev.sargunv.handheld.ui.design.LiftRoom
import dev.sargunv.handheld.ui.design.Motion
import dev.sargunv.handheld.ui.design.liftRoom
import dev.sargunv.handheld.ui.design.motion

/**
 * A lazy row of [focusItem]s. Focus stays in view with room to spare, comes back to the item that
 * had it when it re-enters the row, and doesn't leave through the row's ends.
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
  FocusList(SideWalls, state, itemsMargin = RowItemsMargin) { listModifier ->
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
 * through either end, toward whatever sits above or below.
 */
@Composable
fun FocusLazyColumn(
  modifier: Modifier = Modifier,
  state: LazyListState = rememberLazyListState(),
  contentPadding: PaddingValues = PaddingValues(0.dp),
  verticalArrangement: Arrangement.Vertical = Arrangement.Top,
  walls: Set<FocusDirection> = emptySet(),
  content: LazyListScope.() -> Unit,
) {
  val reach = Design.colors.lift.reach
  FocusList(walls, state, top = reach, bottom = reach) { listModifier ->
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
 * through the top and bottom. Focus doesn't wrap from the end of one line to the next.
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
  FocusList(SideWalls, state, bottom = reach) { listModifier ->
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
 * [bottom] room for a lift: see [liftRoom]. The list pads its content by as much.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FocusList(
  walls: Set<FocusDirection>,
  state: ScrollableState,
  top: Dp = 0.dp,
  bottom: Dp = 0.dp,
  itemsMargin: Float? = null,
  list: @Composable (Modifier) -> Unit,
) {
  val scroll = Design.motion.travel<Float>(Durations.Scroll)
  val bringIntoView =
    remember(itemsMargin, scroll) { ComfortableBringIntoViewSpec(itemsMargin, scroll) }
  val saved = rememberSaveable { mutableStateOf<String?>(null) }
  val scope = LocalFocusScope.current
  val memory = remember(saved, scope) { FocusMemory(saved) { scope?.isRecording ?: true } }
  val listModifier =
    Modifier.focusRequester(memory.group)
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
 * than waiting for it.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class ComfortableBringIntoViewSpec(
  private val itemsMargin: Float? = null,
  private val animation: AnimationSpec<Float> = tween(Durations.Scroll, easing = Motion.Arrive),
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
    val wanted = itemsMargin?.let { size * it } ?: (containerSize * MARGIN_FRACTION)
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
