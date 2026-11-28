package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.FocusLazyRow
import dev.sargunv.handheld.ui.focus.FocusLazyVerticalGrid

/**
 * A shelf: its [title], quiet, over its [content], usually a [ShelfRow]. The title lines up with
 * the page's margin.
 */
@Composable
fun Shelf(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    Text(
      title,
      Modifier.padding(horizontal = Design.metrics.pageMargin).semantics { heading() },
      role = TextRole.ShelfTitle,
      maxLines = 1,
    )
    content()
  }
}

/**
 * A shelf's row of covers or tiles, which runs to the screen's edges and scrolls sideways. Its
 * items line up along their bottoms, with room above them to lift into.
 */
@Composable
fun ShelfRow(
  modifier: Modifier = Modifier,
  state: LazyListState = rememberLazyListState(),
  content: LazyListScope.() -> Unit,
) {
  val metrics = Design.metrics
  FocusLazyRow(
    modifier = modifier.fillMaxWidth(),
    state = state,
    contentPadding = PaddingValues(horizontal = metrics.pageMargin, vertical = metrics.liftRoom),
    horizontalArrangement = Arrangement.spacedBy(Space.l),
    verticalAlignment = Alignment.Bottom,
    content = content,
  )
}

/**
 * A grid of [CoverTile]s, as many columns as fit the screen. Each row leaves room under its covers
 * for the focused one's label.
 */
@Composable
fun CoverGrid(
  modifier: Modifier = Modifier,
  state: LazyGridState = rememberLazyGridState(),
  content: LazyGridScope.() -> Unit,
) {
  val metrics = Design.metrics
  FocusLazyVerticalGrid(
    columns = GridCells.Adaptive(metrics.gridCellWidth),
    modifier = modifier,
    state = state,
    contentPadding = gridPadding(),
    verticalArrangement = Arrangement.spacedBy(Space.s),
    horizontalArrangement = Arrangement.spacedBy(Space.l),
    content = content,
  )
}

/** A grid of [PlatformTile]s or [CollectionTile]s, as many columns as fit the screen. */
@Composable
fun TileGrid(
  modifier: Modifier = Modifier,
  state: LazyGridState = rememberLazyGridState(),
  content: LazyGridScope.() -> Unit,
) {
  FocusLazyVerticalGrid(
    columns = GridCells.Adaptive(Design.metrics.tileWidth),
    modifier = modifier,
    state = state,
    contentPadding = gridPadding(),
    verticalArrangement = Arrangement.spacedBy(Space.l),
    horizontalArrangement = Arrangement.spacedBy(Space.l),
    content = content,
  )
}

@Composable
private fun gridPadding(): PaddingValues {
  val metrics = Design.metrics
  return PaddingValues(
    start = metrics.pageMargin,
    end = metrics.pageMargin,
    top = metrics.liftRoom + 6.dp,
    bottom = Space.xl,
  )
}
