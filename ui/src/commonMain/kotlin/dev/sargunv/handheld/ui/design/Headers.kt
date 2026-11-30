package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.sargunv.handheld.ui.focus.touchOnly
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.input.buttonFor
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * A page's header: its [title], and at its end the [status] of the sync with the server, the one
 * place that shows it, or another fact about the page.
 *
 * @param titleModifier and [statusModifier] apply to the title and the status, such as test tags.
 */
@Composable
fun PageHeader(
  title: String,
  modifier: Modifier = Modifier,
  status: String? = null,
  titleModifier: Modifier = Modifier,
  statusModifier: Modifier = Modifier,
) {
  HeaderRow(modifier) {
    Text(
      title,
      titleModifier.semantics { heading() },
      role = TextRole.Title,
      maxLines = 1,
    )
    Spacer(Modifier.weight(1f))
    Status(status, statusModifier)
  }
}

/**
 * The name of a page that shows no header, such as Home, for accessibility services, which say it
 * as the page's heading. Nothing draws.
 */
@Composable
fun PageName(title: String, modifier: Modifier = Modifier) {
  Box(
    modifier.semantics {
      heading()
      text = AnnotatedString(title)
    },
  )
}

/**
 * The plate along the top inside a platform or a collection: its [title] between its neighbors'
 * names, which L and R step to, and [status] at the end, such as how many games it holds.
 */
@Composable
fun NeighborHeader(
  previous: String?,
  title: String,
  next: String?,
  modifier: Modifier = Modifier,
  status: String? = null,
  titleModifier: Modifier = Modifier,
) {
  TopPlate(modifier) {
    NameCarousel(Names(previous, title, next), Modifier.weight(1f), titleModifier)
    if (status != null) Spacer(Modifier.width(Space.xl))
    Status(status, Modifier)
  }
}

/** A shelf's name between its neighbors', as a [NeighborHeader] shows them. */
@Immutable private data class Names(val previous: String?, val title: String, val next: String?)

/**
 * The names in a [NeighborHeader]: [names]' title between its neighbors' names, quiet and smaller,
 * with the buttons that step to them. When L or R steps to a neighbor, the names slide one place
 * along, like a carousel: the neighbor grows into the title's place as the title shrinks into the
 * neighbor's, the far name leaves, and the next one arrives from the end. Other changes show at
 * once.
 */
@Composable
private fun NameCarousel(names: Names, modifier: Modifier, titleModifier: Modifier) {
  val motion = Design.motion
  var shown by remember { mutableStateOf(names) }
  var from by remember { mutableStateOf<Names?>(null) }
  val progress = remember { Animatable(1f) }
  LaunchedEffect(names) {
    if (names == shown) return@LaunchedEffect
    val step =
      when (names.title) {
        shown.next -> 1
        shown.previous -> -1
        else -> 0
      }
    from = shown.takeIf { step != 0 }
    shown = names
    if (step == 0) return@LaunchedEffect
    progress.snapTo(0f)
    progress.animateTo(1f, motion.arrive(Durations.Turn))
    from = null
  }
  val old = from
  if (old == null || motion.reduced) {
    val alpha = if (old != null) progress.value else 1f
    NameRow(shown, modifier.graphicsLayer { this.alpha = alpha }, titleModifier)
  } else {
    NameSlide(old, shown, { progress.value }, modifier, titleModifier)
  }
}

/** The names at rest, the neighbors giving way first when the row is short of room. */
@Composable
private fun NameRow(names: Names, modifier: Modifier, titleModifier: Modifier) {
  Row(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(Space.m),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (names.previous != null) {
      ShelfGlyph(Action.PreviousShelf)
      Text(
        names.previous,
        Modifier.weight(1f, fill = false),
        role = TextRole.Item,
        quiet = true,
        maxLines = 1,
      )
      Spacer(Modifier.width(Space.s))
    }
    Text(names.title, titleModifier.semantics { heading() }, role = TextRole.Title, maxLines = 1)
    if (names.next != null) {
      Spacer(Modifier.width(Space.s))
      Text(
        names.next,
        Modifier.weight(1f, fill = false),
        role = TextRole.Item,
        quiet = true,
        maxLines = 1,
      )
      ShelfGlyph(Action.NextShelf)
    }
  }
}

/**
 * The names sliding one place along from [from] to [to], as far as [progress]: each name is set at
 * the title's size and scaled down where it's a neighbor, so it can grow and shrink as it moves
 * between the places the two rows at rest give it.
 */
@Composable
private fun NameSlide(
  from: Names,
  to: Names,
  progress: () -> Float,
  modifier: Modifier,
  titleModifier: Modifier,
) {
  val colors = Design.colors
  val type = Design.type
  val forward = to.title == from.next
  // Each name in the slide, with its place before and after: -1 the previous neighbor's, 0 the
  // title's, 1 the next neighbor's, and 2 or -2 just past the ends, where names come and go.
  val moving = buildList {
    val shift = if (forward) -1 else 1
    from.previous?.let { add(it to (-1 to -1 + shift)) }
    add(from.title to (0 to shift))
    from.next?.let { add(it to (1 to 1 + shift)) }
    val arriving = if (forward) to.next else to.previous
    arriving?.let { add(it to ((if (forward) 2 else -2) to (if (forward) 1 else -1))) }
  }
  val neighborScale = type[TextRole.Item].fontSize.value / type[TextRole.Title].fontSize.value
  Layout(
    content = {
      if (to.previous != null) ShelfGlyph(Action.PreviousShelf) else Spacer(Modifier)
      if (to.next != null) ShelfGlyph(Action.NextShelf) else Spacer(Modifier)
      for ((name, places) in moving) {
        val (start, end) = places
        fun place() = start + (end - start) * progress()
        val isTitle = end == 0
        BasicText(
          name,
          (if (isTitle) titleModifier.semantics { heading() } else Modifier).graphicsLayer {
            val place = place()
            val nearness = (1f - abs(place)).coerceIn(0f, 1f)
            val scale = neighborScale + (1f - neighborScale) * nearness
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0.5f)
            // Names past the neighbors' places are gone by halfway to the end.
            alpha = ((1.5f - abs(place)) * 2f).coerceIn(0f, 1f)
          },
          style = type[TextRole.Title],
          maxLines = 1,
          color = {
            val place = place()
            lerp(colors.quiet, colors.ink, (1f - abs(place)).coerceIn(0f, 1f))
          },
        )
      }
    },
    modifier = modifier.clipToBounds(),
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val previousGlyph = measurables[0].measure(loose)
    val nextGlyph = measurables[1].measure(loose)
    val texts = measurables.drop(2).map { it.measure(loose.copy(maxWidth = Constraints.Infinity)) }
    val gap = Space.m.roundToPx()
    val pause = Space.s.roundToPx() + gap
    val glyph = maxOf(previousGlyph.width, nextGlyph.width)
    val widths = texts.map { it.width.toFloat() }
    // Where each place starts in a row at rest that has [names] in it, by the width of each name
    // set at the title's size.
    fun placesOf(previous: Float?, title: Float, next: Float?): Map<Int, Float> {
      var x = 0f
      val places = mutableMapOf<Int, Float>()
      if (previous != null) {
        x += glyph + gap
        places[-1] = x
        x += previous * neighborScale + gap + pause
      }
      places[0] = x
      x += title + gap + pause
      places[1] = x
      return places
    }
    fun widthOf(name: String?) =
      moving.indexOfFirst { it.first == name }.let { widths.getOrNull(it) }
    val before = placesOf(widthOf(from.previous), widthOf(from.title)!!, widthOf(from.next))
    val after = placesOf(widthOf(to.previous), widthOf(to.title)!!, widthOf(to.next))
    val height = maxOf(texts.maxOf { it.height }, previousGlyph.height, nextGlyph.height)
    layout(constraints.maxWidth, height) {
      val p = progress()
      fun xOf(place: Int, places: Map<Int, Float>, width: Float): Float =
        when (place) {
          -2 -> places.getValue(-1) - width * neighborScale - pause
          2 -> places.getValue(1) + width
          -1 -> places[-1] ?: (places.getValue(0) - width * neighborScale - pause)
          else -> places[place] ?: places.getValue(0)
        }
      for ((index, entry) in moving.withIndex()) {
        val (start, end) = entry.second
        val width = widths[index]
        val x0 = xOf(start, before, width)
        val x1 = xOf(end, after, width)
        val text = texts[index]
        text.place(
          (x0 + (x1 - x0) * p).roundToInt(),
          (height - text.height) / 2,
        )
      }
      // The buttons stay at the ends of the names, as the row at rest has them.
      fun lerp(a: Float, b: Float) = a + (b - a) * p
      if (to.previous != null) previousGlyph.place(0, (height - previousGlyph.height) / 2)
      if (to.next != null) {
        fun nextEnd(places: Map<Int, Float>, names: Names) =
          places.getValue(1) + (widthOf(names.next) ?: 0f) * neighborScale + gap
        val end =
          if (from.next != null) lerp(nextEnd(before, from), nextEnd(after, to))
          else nextEnd(after, to)
        nextGlyph.place(end.roundToInt(), (height - nextGlyph.height) / 2)
      }
    }
  }
}

/**
 * A page's tabs on the plate along its top, which L and R switch, with the buttons at either end,
 * and [status] at the plate's end, such as how many games the tab holds. Every label is the same
 * size and weight, so no tab moves as the selection does: the [selected] one is in ink, with a mark
 * under it, and the rest are quiet. On a switch the labels cross-fade and the mark slides and
 * stretches to the new tab. A tap on a tab selects it.
 *
 * @param tabModifier applies to each tab by its index, such as a test tag.
 */
@Composable
fun Tabs(
  tabs: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  status: String? = null,
  tabModifier: (Int) -> Modifier = { Modifier },
) {
  val colors = Design.colors
  val motion = Design.motion
  // Where each tab sits in the row, for the mark to slide between.
  val tabBounds = remember { mutableStateMapOf<Int, Rect>() }
  val markStart = remember { Animatable(Float.NaN) }
  val markEnd = remember { Animatable(Float.NaN) }
  val target = tabBounds[selected]
  LaunchedEffect(target) {
    if (target == null) return@LaunchedEffect
    // The mark starts under the selected tab, and slides only when the selection moves.
    if (markStart.value.isNaN()) {
      markStart.snapTo(target.left)
      markEnd.snapTo(target.right)
      return@LaunchedEffect
    }
    // It stretches as it goes: the edge it moves toward leads, and the other catches up.
    val forward = target.left > markStart.value
    val lead = motion.arrive<Float>(Durations.Turn * 2 / 3)
    val follow = motion.arrive<Float>(Durations.Turn - MarkLag, MarkLag)
    coroutineScope {
      launch { markStart.animateTo(target.left, if (forward) follow else lead) }
      launch { markEnd.animateTo(target.right, if (forward) lead else follow) }
    }
  }
  TopPlate(modifier) {
    Row(
      Modifier.weight(1f).drawBehind {
        val tab = tabBounds[selected] ?: return@drawBehind
        val start = markStart.value.takeUnless { it.isNaN() } ?: tab.left
        val end = markEnd.value.takeUnless { it.isNaN() } ?: tab.right
        val height = MarkHeight.toPx()
        drawRoundRect(
          colors.ink,
          topLeft = Offset(start, tab.bottom - height),
          size = Size(end - start, height),
          cornerRadius = CornerRadius(height / 2),
        )
      },
      horizontalArrangement = Arrangement.spacedBy(Space.xl),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ShelfGlyph(Action.PreviousShelf)
      tabs.forEachIndexed { index, tab ->
        val isSelected = index == selected
        val emphasis by animateFloatAsState(if (isSelected) 1f else 0f, motion.switchSpec())
        Box(
          tabModifier(index)
            .onPlaced { tabBounds[index] = it.boundsInParent() }
            .semantics { this.selected = isSelected }
            .touchOnly(Role.Tab) { onSelect(index) }
            // Room under the label for the mark.
            .padding(bottom = Space.xs + MarkHeight),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            tab,
            role = TextRole.Item,
            color = lerp(colors.quiet, colors.ink, emphasis),
            maxLines = 1,
          )
        }
      }
      ShelfGlyph(Action.NextShelf)
    }
    if (status != null) Spacer(Modifier.width(Space.xl))
    Status(status, Modifier)
  }
}

/** The height of the mark under the selected tab. */
private val MarkHeight = 2.dp

/** How long the trailing edge of the mark waits before it follows the leading one. */
private const val MarkLag = 40

@Composable
private fun HeaderRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
  val metrics = Design.metrics
  Row(
    modifier
      .fillMaxWidth()
      .padding(start = metrics.pageMargin, end = metrics.pageMargin, top = metrics.pageTop)
      .height(40.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
  )
}

/** The plate along a page's top, over its content, which passes under it and is cut at its edge. */
@Composable
private fun TopPlate(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
  Row(
    modifier
      .fillMaxWidth()
      // Over the content after it, so its shadow falls on that.
      .zIndex(1f)
      .plate(below = false)
      .height(TopPlateHeight)
      .padding(horizontal = Design.metrics.pageMargin),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
  )
}

@Composable
private fun Status(status: String?, modifier: Modifier) {
  if (status == null) return
  Text(
    status,
    modifier.semantics { liveRegion = LiveRegionMode.Polite },
    role = TextRole.Small,
    quiet = true,
    maxLines = 1,
  )
}

/**
 * The plate along the bottom edge of the upper screen, which the page's content passes under. It
 * holds the button hints at its end, each naming the button that performs its action, and at its
 * start [status], the sync's state on the pages that show it, the one place it shows. Each screen
 * places one and fills it with what its buttons do there. Start opens the main menu on every page,
 * so no hint says it.
 *
 * @param statusModifier applies to the status, such as a test tag.
 */
@Composable
fun HintBar(
  hints: List<Hint>,
  modifier: Modifier = Modifier,
  status: String? = null,
  statusModifier: Modifier = Modifier,
) {
  // Inside turning content, the plate stays still over it, and only holds the room here.
  val relay = LocalPlateRelay.current
  if (relay != null) {
    relay.Hold { HintBar(hints, Modifier, status, statusModifier) }
    Spacer(modifier.fillMaxWidth().height(Design.metrics.hintBarHeight))
    return
  }
  Row(
    modifier
      .fillMaxWidth()
      .plate(below = true)
      .padding(horizontal = Design.metrics.pageMargin)
      .height(Design.metrics.hintBarHeight),
    horizontalArrangement = Arrangement.spacedBy(22.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Status(status, statusModifier)
    Spacer(Modifier.weight(1f))
    for (hint in hints) {
      val button = buttonFor(hint.action)
      // The button and what it does make one element for accessibility services.
      Row(
        Modifier.semantics(mergeDescendants = true) {}.testTag("hint:${hint.action.name}"),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (button != null) ButtonGlyph(button, axis = hint.axis)
        Text(hint.label, role = TextRole.Small, quiet = true, maxLines = 1)
      }
    }
  }
}

/** The button that steps between shelves or tabs, which accessibility services skip. */
@Composable
private fun ShelfGlyph(action: Action) {
  val button = buttonFor(action) ?: return
  ButtonGlyph(button, Modifier.clearAndSetSemantics {})
}
