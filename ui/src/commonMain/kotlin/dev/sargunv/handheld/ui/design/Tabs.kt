package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.sargunv.handheld.ui.focus.FocusParking
import dev.sargunv.handheld.ui.focus.LocalFocusScopes
import dev.sargunv.handheld.ui.focus.isDialogOpen
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.buttonFor
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filterIsInstance

/**
 * The plate along the top of a page with tabs, over its content, which passes under it and is cut
 * at its edge. It holds the page's row of [Tabs].
 */
@Composable
fun TabPlate(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(
    modifier
      .fillMaxWidth()
      // Over the content after it, so its shadow falls on that.
      .zIndex(1f)
      .plate(below = false)
      .padding(horizontal = Design.metrics.pageMargin),
    content = content,
  )
}

/**
 * The pages' place, which moves only by its own drags and flings, a strip's drag, and the moves
 * asked of it. What a page's content leaves of its own scrolling, such as a shelf at its end, or a
 * focused item brought into view there, never moves it.
 */
internal class TabPager(page: Int, private val count: () -> Int) : PagerState(page) {
  override val pageCount: Int
    get() = count()

  // The content's scrolling hands what it leaves over here.
  override fun dispatchRawDelta(delta: Float): Float = 0f

  /** Moves the pages by [delta] pixels, as a drag of the strip does. Returns how far they moved. */
  fun drag(delta: Float): Float = super.dispatchRawDelta(delta)
}

/**
 * What a row of [Tabs] and the [TabPages] under it share: one pager, so a swipe of the pages
 * scrolls the strip of labels with them, and a drag of the strip moves the pages. Make one with
 * [rememberTabsState].
 */
@Stable
class TabsState internal constructor(internal val pager: TabPager) {
  internal var selectedState: State<Int>? = null
  internal var onSelectState: State<(Int) -> Unit>? = null

  /** The selected tab: its page is the one that holds focus, and its label is in ink. */
  val selected: Int
    get() = selectedState?.value ?: pager.currentPage

  /** Selects the tab at [index], as a tap on it does. */
  internal fun select(index: Int) {
    onSelectState?.value?.invoke(index)
  }

  /** How many moves of the pages to the selected tab are under way. */
  internal var steering by mutableIntStateOf(0)

  /** Whether [TabPages] show the pages, so they can slide. */
  internal var paged = false

  /** The drags of the strip. */
  internal val stripInteractions = MutableInteractionSource()

  /** Where the pages are, as the index of the page in view: between two while they slide. */
  internal val position: Float
    get() {
      val last = (pager.pageCount - 1).coerceAtLeast(0)
      return (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, last.toFloat())
    }

  /** The middle of each label along the strip, from its last layout. */
  internal var centers = FloatArray(0)

  /** The place along the strip that [position] puts in its middle. */
  internal fun centerAt(position: Float): Float {
    if (centers.isEmpty()) return 0f
    val low = floor(position).toInt().coerceIn(0, centers.lastIndex)
    val high = ceil(position).toInt().coerceIn(0, centers.lastIndex)
    return centers[low] + (centers[high] - centers[low]) * (position - low)
  }

  /** The position that puts the place [center] along the strip in its middle. */
  internal fun positionAt(center: Float): Float {
    if (centers.size < 2 || center <= centers[0]) return 0f
    for (i in 1..centers.lastIndex) {
      if (center <= centers[i]) {
        return i - 1 + (center - centers[i - 1]) / (centers[i] - centers[i - 1])
      }
    }
    return centers.lastIndex.toFloat()
  }

  /**
   * The strip's scrolling, in its own pixels, forward toward the last tab. It moves the pages: a
   * drag from one label's middle to the next's moves them one page.
   */
  internal val strip = ScrollableState { delta ->
    val page = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
    val from = position
    val to = positionAt(centerAt(from) + delta)
    val pixels = (to - from) * page
    if (page <= 0 || pixels == 0f) return@ScrollableState 0f
    delta * (pager.drag(pixels) / pixels)
  }
}

/**
 * The state of a row of [Tabs] and the [TabPages] under it, with [count] tabs, of which [selected]
 * shows. A change of [selected] slides the pages to it, and the strip with them. A swipe of the
 * pages, or a drag of the strip, that comes to rest on another tab calls [onSelect] with it, as a
 * tap on its label does.
 */
@Composable
fun rememberTabsState(selected: Int, count: Int, onSelect: (Int) -> Unit): TabsState {
  val counted = rememberUpdatedState(count)
  val pager =
    rememberSaveable(saver = Saver({ it.currentPage }, { TabPager(it) { counted.value } })) {
      TabPager(selected) { counted.value }
    }
  val state = remember(pager) { TabsState(pager) }
  state.selectedState = rememberUpdatedState(selected)
  state.onSelectState = rememberUpdatedState(onSelect)
  val motion = Design.motion
  LaunchedEffect(state, selected) {
    if (pager.currentPage == selected && pager.currentPageOffsetFraction == 0f)
      return@LaunchedEffect
    // Pages that don't show, or reduced motion, go straight there.
    if (!state.paged || motion.reduced) {
      pager.requestScrollToPage(selected)
      return@LaunchedEffect
    }
    state.steering++
    try {
      pager.animateScrollToPage(
        selected,
        animationSpec = tween(Durations.Page, easing = Motion.Arrive),
      )
    } finally {
      state.steering--
    }
  }
  // Once the pages rest after a swipe or a drag of the strip, the tab they rest on is selected.
  LaunchedEffect(state) {
    snapshotFlow {
      val moving = state.steering > 0 || pager.isScrollInProgress || state.strip.isScrollInProgress
      if (moving) null else pager.currentPage
    }
      .collect { page -> if (page != null && page != state.selected) state.select(page) }
  }
  // A drag of the strip takes over from the pages' own movement.
  LaunchedEffect(state) {
    state.stripInteractions.interactions.filterIsInstance<DragInteraction.Start>().collect {
      pager.stopScroll(MutatePriority.UserInput)
    }
  }
  return state
}

/**
 * A row of tabs on a [TabPlate], which L and R switch, stopping at the ends. The buttons are pinned
 * to the row's ends, and the labels scroll between them with the one in view always in the middle,
 * in ink with a mark under it, and the rest quiet. Every label is the same size and weight, so
 * nothing moves with a label's width: as the pages slide, the labels slide along under the mark,
 * which stays in the middle and takes the new label's width. A button with nothing to switch to
 * fades.
 *
 * A tap on a tab selects it. A drag of the strip scrolls it, and the pages under it with it; let
 * go, it settles with a label in the middle, or flung, slides on and settles on a further one.
 *
 * @param badge a small count beside a tab's label, by its index, such as a queue's, which takes no
 *   room in the row.
 * @param description what accessibility services say for a tab, by its index, in place of its
 *   label, such as one that says what its badge counts.
 * @param tabModifier applies to each tab by its index, such as a test tag.
 */
@Composable
fun Tabs(
  tabs: List<String>,
  state: TabsState,
  modifier: Modifier = Modifier,
  badge: (Int) -> String? = { null },
  description: (Int) -> String? = { null },
  tabModifier: (Int) -> Modifier = { Modifier },
) {
  val selected = state.selected
  Row(
    modifier.fillMaxWidth().height(if (Design.metrics.isShort) 40.dp else 44.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    StepGlyph(Action.PreviousShelf, enabled = selected > 0)
    Spacer(Modifier.width(Space.m))
    TabStrip(tabs, state, badge, description, tabModifier, Modifier.weight(1f))
    Spacer(Modifier.width(Space.m))
    StepGlyph(Action.NextShelf, enabled = selected < tabs.lastIndex)
  }
}

/**
 * The labels of [Tabs], in a strip that keeps the page in view's label in its middle, and fades at
 * its ends, where the labels pass out of sight.
 */
@Composable
private fun TabStrip(
  tabs: List<String>,
  state: TabsState,
  badge: (Int) -> String?,
  description: (Int) -> String?,
  tabModifier: (Int) -> Modifier,
  modifier: Modifier,
) {
  val colors = Design.colors
  // Behind a dialog, a screen reader can reach the tabs but not press them.
  val active = LocalFocusScopes.current?.isDialogOpen != true
  val selected = state.selected
  val position = state.position
  val gap = Space.xl
  val fade = StripFade
  Layout(
    content = {
      Box(Modifier.background(colors.ink, Shapes.pill))
      tabs.forEachIndexed { index, tab ->
        val nearness = (1f - abs(position - index)).coerceIn(0f, 1f)
        val said = description(index)
        TabLabel(
          tab,
          badge(index),
          lerp(colors.quiet, colors.ink, nearness),
          tabModifier(index)
            .semantics {
              this.selected = index == selected
              if (said != null) contentDescription = said
            }
            .then(if (active) Modifier.touchOnly(Role.Tab) { state.select(index) } else Modifier),
          hideLabel = said != null,
        )
      }
    },
    modifier =
      modifier
        .scrollable(
          state.strip,
          Orientation.Horizontal,
          enabled = active,
          // Forward is toward the last tab, as for a row that scrolls.
          reverseDirection =
            ScrollableDefaults.reverseDirection(
              LocalLayoutDirection.current,
              Orientation.Horizontal,
              reverseScrolling = false,
            ),
          flingBehavior = rememberSnapFlingBehavior(remember(state) { LabelSnap(state) }),
          interactionSource = state.stripInteractions,
        )
        .clipToBounds()
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
          drawContent()
          val edge = (fade.toPx() / size.width).coerceAtMost(0.5f)
          drawRect(
            Brush.horizontalGradient(
              0f to Color.Transparent,
              edge to Color.Black,
              1f - edge to Color.Black,
              1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
          )
        },
  ) { measurables, constraints ->
    val loose = Constraints(maxHeight = constraints.maxHeight)
    val labels = measurables.drop(1).map { it.measure(loose) }
    val spacing = gap.roundToPx()
    val starts = IntArray(labels.size)
    var x = 0
    labels.forEachIndexed { index, label ->
      starts[index] = x
      x += label.width + spacing
    }
    state.centers = FloatArray(labels.size) { starts[it] + labels[it].width / 2f }
    // The mark's width, between the widths of the two labels it's sliding between.
    val at = state.position.coerceIn(0f, labels.lastIndex.coerceAtLeast(0).toFloat())
    val low = floor(at).toInt().coerceAtLeast(0)
    val high = ceil(at).toInt().coerceAtMost(labels.lastIndex).coerceAtLeast(0)
    val width = constraints.maxWidth
    val height = labels.maxOfOrNull { it.height } ?: 0
    val markWidth =
      if (labels.isEmpty()) 0
      else (labels[low].width + (labels[high].width - labels[low].width) * (at - low)).roundToInt()
    val markHeight = MarkHeight.roundToPx()
    val mark = measurables[0].measure(Constraints.fixed(markWidth, markHeight))
    // The row's whole height, so the mark under the labels isn't cut off.
    val stripHeight =
      if (constraints.hasBoundedHeight) constraints.maxHeight
      else height + (MarkGap + MarkHeight).roundToPx() * 2
    layout(width, stripHeight) {
      val shift = width / 2f - state.centerAt(at)
      // The labels sit in the middle, in line with the buttons, and the mark just under them.
      val top = (stripHeight - height) / 2
      labels.forEachIndexed { index, label ->
        label.place((starts[index] + shift).roundToInt(), top)
      }
      mark.place((width - markWidth) / 2, top + height + MarkGap.roundToPx())
    }
  }
}

/**
 * Where a drag of the strip comes to rest: flung, as far as the fling would carry it, and then on
 * the label nearest there, in the middle.
 */
private class LabelSnap(private val state: TabsState) : SnapLayoutInfoProvider {
  override fun calculateApproachOffset(velocity: Float, decayOffset: Float): Float {
    val now = state.centerAt(state.position)
    val landing = state.positionAt(now + decayOffset).roundToInt()
    return state.centerAt(landing.toFloat()) - now
  }

  override fun calculateSnapOffset(velocity: Float): Float {
    val position = state.position
    return state.centerAt(position.roundToInt().toFloat()) - state.centerAt(position)
  }
}

/**
 * The pages of a row of [Tabs], side by side, which a swipe across slides between, as the strip
 * does: the page follows the finger, and the next one comes in beside it. A swipe along something
 * in the page that scrolls sideways, such as a shelf, scrolls only that, even at its end. Only the
 * selected tab's page holds focus, and only its [HintBar] shows, still, along the bottom while the
 * pages slide under it.
 *
 * @param key identifies the page at each index, so a page keeps its state when tabs come and go.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabPages(
  state: TabsState,
  modifier: Modifier = Modifier,
  key: ((Int) -> Any)? = null,
  page: @Composable (Int) -> Unit,
) {
  // Inside turning content, the turning's relay keeps the plate still; otherwise this does.
  val outer = LocalPlateRelay.current
  val relay = outer ?: remember { PlateRelay() }
  // Where the pages beside hand their plates, which never shows.
  val aside = remember { PlateRelay() }
  val active = LocalFocusScopes.current?.isDialogOpen != true
  val selected = state.selected
  DisposableEffect(state) {
    state.paged = true
    onDispose { state.paged = false }
  }
  // Focus moving within a page brings items into view in the page's own lists, never by moving
  // the pages: a field or a tile near a page's edge doesn't slide in some of the next page.
  val spec = LocalBringIntoViewSpec.current
  Box(modifier) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides StayPut) {
      HorizontalPager(state.pager, Modifier.fillMaxSize(), key = key, userScrollEnabled = active) {
        index ->
        val shows = index == selected
        CompositionLocalProvider(
          LocalBringIntoViewSpec provides spec,
          LocalPlateRelay provides if (shows) relay else aside,
        ) {
          FocusParking(parked = !shows) { page(index) }
        }
      }
    }
    if (outer == null) relay.Plate(this)
  }
}

/** Brings nothing into view by scrolling. */
@OptIn(ExperimentalFoundationApi::class)
private object StayPut : BringIntoViewSpec {
  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

/** A tab's [label], and its [badge], if any, raised beside it, out of the row's way. */
@Composable
private fun TabLabel(
  label: String,
  badge: String?,
  color: Color,
  modifier: Modifier,
  hideLabel: Boolean,
) {
  val quiet = if (hideLabel) Modifier.clearAndSetSemantics {} else Modifier
  Layout(
    content = {
      Text(label, quiet, role = TextRole.Item, color = color, maxLines = 1)
      if (badge != null) {
        Text(
          badge,
          Modifier.clearAndSetSemantics {},
          role = TextRole.Small,
          quiet = true,
          maxLines = 1,
        )
      }
    },
    modifier = modifier,
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val text = measurables[0].measure(loose)
    val count = measurables.getOrNull(1)?.measure(loose)
    layout(text.width, text.height) {
      text.place(0, 0)
      count?.place(text.width + Space.xxs.roundToPx(), -Space.xxs.roundToPx())
    }
  }
}

/** The button that steps along some [Tabs], faded where there's nothing to step to. */
@Composable
private fun StepGlyph(action: Action, enabled: Boolean) {
  val button = buttonFor(action) ?: return
  ButtonGlyph(button, Modifier.alpha(if (enabled) 1f else SpentGlyph).clearAndSetSemantics {})
}

/** The height of the mark under the selected tab, and the space between them. */
private val MarkHeight = 2.dp
private val MarkGap = Space.xs

/** How far in from a strip's ends its labels fade out. */
private val StripFade = 28.dp

/** How much of its color a button with nothing to step to keeps. */
private const val SpentGlyph = 0.35f
