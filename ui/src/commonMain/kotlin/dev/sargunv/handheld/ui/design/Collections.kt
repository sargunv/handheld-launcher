package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key as identity
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.FocusLazyColumn
import dev.sargunv.handheld.ui.focus.FocusLazyRow

/**
 * The shelf under what stands in a row: its front's height, and the room under the front for a
 * label, such as the focused cover's.
 */
@Immutable internal data class ShelfLedge(val front: Dp, val room: Dp)

/**
 * The ledge of the shelf an item stands on. Outside a shelf, an item has the room a grid's row
 * gives it.
 */
internal val LocalShelfLedge = staticCompositionLocalOf { ShelfLedge(GridFront, GridRoom) }

/** The gap between a shelf's front and a label under it. */
internal val LabelGap = 8.dp

/**
 * A named shelf, such as one of Home's: its items, usually covers, standing [standing] high along
 * the solid front of the shelf, which carries its [name] like a library shelf's label. Its row runs
 * to the screen's edges and scrolls sideways, with room above its items to lift into. With
 * [labels], the shelf leaves room under its front for the focused item's label.
 */
@Composable
fun Shelf(
  name: String,
  standing: Dp,
  modifier: Modifier = Modifier,
  labels: Boolean = true,
  state: LazyListState = rememberLazyListState(),
  content: LazyListScope.() -> Unit,
) {
  val metrics = Design.metrics
  val ledge = ShelfLedge(ShelfFront, if (labels) metrics.coverLabelHeight else Space.xl)
  Box(modifier.fillMaxWidth()) {
    // The front and its name first, so what stands on the shelf, and its lift, draw over them.
    Box(
      Modifier.padding(top = metrics.liftRoom + standing)
        .fillMaxWidth()
        .height(ledge.front)
        .shelfFront(0.dp, ledge.front)
        .padding(horizontal = metrics.pageMargin),
      contentAlignment = Alignment.CenterStart,
    ) {
      Text(
        name,
        Modifier.semantics { heading() },
        role = TextRole.Small,
        quiet = true,
        maxLines = 1,
      )
    }
    CompositionLocalProvider(LocalShelfLedge provides ledge) {
      FocusLazyRow(
        modifier =
          Modifier.fillMaxWidth().height(metrics.liftRoom + standing + ledge.front + ledge.room),
        state = state,
        contentPadding =
          PaddingValues(
            start = metrics.pageMargin,
            end = metrics.pageMargin,
            top = metrics.liftRoom,
          ),
        horizontalArrangement = Arrangement.spacedBy(Space.l),
        verticalAlignment = Alignment.Top,
        content = content,
      )
    }
  }
}

/**
 * Where a [ShelfGrid]'s items are, in rows, so it can scroll to one. It opens at the row with the
 * item at [initialItem] in the grid's items.
 */
@Stable
class ShelfGridState
internal constructor(internal val list: LazyListState, internal var initialItem: Int?) {
  internal var rows: List<ShelfGridRow> = emptyList()

  /** The key of the item that last had focus in the grid, or null before one has. */
  internal var focusedKey: String? = null

  /** Scrolls to the row with the item at [index] in the grid's items. */
  suspend fun scrollToItem(index: Int) {
    val row = rows.indexOfFirst { index in it.items }
    if (row >= 0) list.scrollToItem(row)
  }
}

@Composable
fun rememberShelfGridState(initialItem: Int = 0): ShelfGridState {
  val list = rememberLazyListState()
  return remember(list) { ShelfGridState(list, initialItem.takeIf { it > 0 }) }
}

/** A [ShelfGrid]'s [rows] of the items with [keys], as it last laid them out. */
private class ShelfGridLayout(var rows: List<ShelfGridRow>, var keys: List<String>) {
  /** The row of the item with [key], or -1. */
  fun rowOf(key: String?): Int {
    val index = keys.indexOf(key ?: return -1)
    return rows.indexOfFirst { index in it.items }
  }
}

/**
 * A row of a [ShelfGrid]: its [items], by index, the gap between them, and how much wider than its
 * own width each item [grows].
 */
@Immutable internal data class ShelfGridRow(val items: IntRange, val gap: Dp, val grows: Dp = 0.dp)

/** How a [ShelfGrid]'s rows fill the width. */
enum class ShelfFill {
  /** They don't: a shelf of mixed shapes has a ragged end. */
  None,

  /** The gaps stretch, for things of one shape, such as one platform's covers. */
  Gaps,

  /** The items stretch, for things with no shape of their own, such as tiles. */
  Items,
}

/**
 * A grid of [items] on shelves, a row on each: as many as fit the width stand on a thin shelf, each
 * [width] wide by its [key] and [standing] high, with room under the shelf for the focused one's
 * label when there are [labels]. A row is a shelf of mixed shapes, with a gap between items and a
 * ragged end, unless it [fill]s the width. Left and Right don't leave a row. When items join or
 * leave before the focused one, as a sync brings games, its row stays where it was on the screen,
 * so focus stays on it. A grid longer than the screen has a scrollbar in the page's margin.
 */
@Composable
fun <T> ShelfGrid(
  items: List<T>,
  key: (T) -> String,
  width: (T) -> Dp,
  standing: Dp,
  modifier: Modifier = Modifier,
  fill: ShelfFill = ShelfFill.None,
  labels: Boolean = true,
  state: ShelfGridState = rememberShelfGridState(),
  item: @Composable (T) -> Unit,
) {
  val metrics = Design.metrics
  val ledge = ShelfLedge(GridFront, if (labels) GridRoom else Space.xl)
  BoxWithConstraints(modifier) {
    val room = maxWidth - metrics.pageMargin * 2
    // The widths can change with the screen's height as well as the items, so they key the rows.
    val widths = items.map(width)
    val rows = remember(widths, room, fill) { packRows(widths, room, Space.l, fill) }
    val keys = items.map(key)
    val before = remember { ShelfGridLayout(emptyList(), emptyList()) }
    state.rows = rows
    SideEffect {
      // The focused item's row moved, so the list moves as far, before it lays out again.
      val focused = state.focusedKey
      val was = before.rowOf(focused)
      val now = rows.indexOfFirst { keys.indexOf(focused) in it.items }
      if (was >= 0 && now >= 0 && was != now && state.initialItem == null) {
        val list = state.list
        list.requestScrollToItem(
          (list.firstVisibleItemIndex + now - was).coerceAtLeast(0),
          list.firstVisibleItemScrollOffset,
        )
      }
      before.rows = rows
      before.keys = keys
    }
    SideEffect {
      val first = state.initialItem ?: return@SideEffect
      state.initialItem = null
      val row = rows.indexOfFirst { first in it.items }
      if (row > 0) state.list.requestScrollToItem(row)
    }
    CompositionLocalProvider(LocalShelfLedge provides ledge) {
      // A long grid's scrollbar runs where a pane's does, near the screen's side.
      ScrollbarBox(state.list, Modifier.fillMaxSize(), line = metrics.listMargin / 2) { drags ->
        FocusLazyColumn(
          modifier = Modifier.fillMaxSize(),
          state = state.list,
          contentPadding = PaddingValues(top = metrics.liftRoom + Space.s, bottom = Space.xl),
          walls = SideWalls,
          scrollbarDrags = drags,
        ) {
          items(rows.size, key = { key(items[rows[it].items.first]) }) { index ->
            val row = rows[index]
            Row(
              Modifier.fillMaxWidth()
                .height(standing + ledge.front + ledge.room)
                .shelfFront(standing, ledge.front)
                .focusProperties {
                  onExit = { if (requestedFocusDirection in SideWalls) cancelFocusChange() }
                }
                .focusGroup()
                .padding(horizontal = metrics.pageMargin),
              horizontalArrangement = Arrangement.spacedBy(row.gap),
            ) {
              for (i in row.items) {
                // Each item keeps its own state and focus as others join or leave its row.
                val itemKey = key(items[i])
                identity(itemKey) {
                  Box(
                    Modifier.width(widths[i] + row.grows).onFocusChanged {
                      if (it.hasFocus) state.focusedKey = itemKey
                    },
                  ) {
                    item(items[i])
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

/**
 * A [ShelfGrid] of covers, such as a list of games, each [height] high: [items], each shown by
 * [art]. Each cover takes its shape as the grid lays it out, before its art has loaded, and keeps
 * it, so no row reflows as art arrives; [cover] gets that shape to give its [CoverTile].
 */
@Composable
fun <T> CoverGrid(
  items: List<T>,
  key: (T) -> String,
  art: (T) -> CoverArt,
  height: Dp,
  modifier: Modifier = Modifier,
  fill: Boolean = false,
  state: ShelfGridState = rememberShelfGridState(),
  cover: @Composable (item: T, aspect: Float) -> Unit,
) {
  val shapes = LocalCoverShapes.current
  val aspects =
    remember(items, shapes) { items.associate { key(it) to reservedAspect(art(it), shapes) } }
  ShelfGrid(
    items,
    key,
    width = { height * aspects.getValue(key(it)) },
    standing = height,
    modifier = modifier,
    fill = if (fill) ShelfFill.Gaps else ShelfFill.None,
    state = state,
  ) {
    cover(it, aspects.getValue(key(it)))
  }
}

/**
 * Packs items of [widths] into rows of [room], at least [gap] apart. Each full row that should
 * [fill] the room stretches its gaps or its items to, and the last row stretches as much as the row
 * before when it fits.
 */
internal fun packRows(widths: List<Dp>, room: Dp, gap: Dp, fill: ShelfFill): List<ShelfGridRow> {
  val rows = mutableListOf<ShelfGridRow>()
  var start = 0
  while (start < widths.size) {
    var end = start
    var used = widths[start]
    while (end + 1 < widths.size && used + gap + widths[end + 1] <= room) {
      end++
      used += gap + widths[end]
    }
    val count = end - start + 1
    val spare = room - used
    val before = rows.lastOrNull()
    val last = end == widths.lastIndex && before != null
    rows +=
      when (fill) {
        ShelfFill.None -> ShelfGridRow(start..end, gap)
        ShelfFill.Gaps ->
          when {
            count < 2 -> ShelfGridRow(start..end, gap)
            !last -> ShelfGridRow(start..end, gap + spare / (count - 1))
            (before.gap - gap) * (count - 1) <= spare -> ShelfGridRow(start..end, before.gap)
            else -> ShelfGridRow(start..end, gap)
          }
        ShelfFill.Items ->
          when {
            !last -> ShelfGridRow(start..end, gap, grows = spare / count)
            before.grows * count <= spare -> ShelfGridRow(start..end, gap, before.grows)
            else -> ShelfGridRow(start..end, gap)
          }
      }
    start = end + 1
  }
  return rows
}

private val SideWalls = setOf(FocusDirection.Left, FocusDirection.Right)

/** A named shelf's front, which carries its name. */
private val ShelfFront = 22.dp

/** A grid row's shelf, too thin for a name. */
private val GridFront = 6.dp

/** The room under a grid row's shelf for the focused item's label. */
private val GridRoom = 58.dp
