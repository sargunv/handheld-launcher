package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * A strip of covers, such as a platform's recent games on the lower screen: one row of [covers],
 * [height] high at their true shapes, as many as fit the width whole. It doesn't take focus, and
 * accessibility services skip it, since it shows what the text beside it says.
 */
@Composable
fun CoverStrip(covers: List<CoverArt>, height: Dp, modifier: Modifier = Modifier) {
  CoverRows(covers, height, rows = 1, modifier)
}

/**
 * A mosaic of covers, such as a collection's on the lower screen: [covers] in up to [rows] rows,
 * each [height] high, as many as fit whole in its width and height. Like [CoverStrip], it doesn't
 * take focus.
 */
@Composable
fun CoverMosaic(covers: List<CoverArt>, height: Dp, modifier: Modifier = Modifier, rows: Int = 2) {
  CoverRows(covers, height, rows, modifier)
}

/** [covers] laid out in rows from the start, leaving out those that don't fit whole. */
@Composable
private fun CoverRows(covers: List<CoverArt>, height: Dp, rows: Int, modifier: Modifier) {
  Layout(
    // Keyed by art, so a cover never starts from another's loaded image.
    content = { for (art in covers) key(art) { Cover(art, height) } },
    modifier = modifier.fillMaxWidth().clearAndSetSemantics {},
  ) { measurables, constraints ->
    val gap = Space.s.roundToPx()
    val rowHeight = height.roundToPx()
    val width = constraints.maxWidth
    val fit =
      if (constraints.hasBoundedHeight) (constraints.maxHeight + gap) / (rowHeight + gap) else rows
    val shownRows = minOf(rows, fit)
    val placed = mutableListOf<Triple<Placeable, Int, Int>>()
    var row = 0
    var x = 0
    for (measurable in measurables) {
      val placeable = measurable.measure(Constraints(maxWidth = width, maxHeight = rowHeight))
      if (x > 0 && x + placeable.width > width) {
        row++
        x = 0
      }
      if (row >= shownRows) break
      // Each row lines its covers up along the bottom, like a shelf.
      placed += Triple(placeable, x, row * (rowHeight + gap) + rowHeight - placeable.height)
      x += placeable.width + gap
    }
    val used = if (placed.isEmpty()) 0 else minOf(row, shownRows - 1) + 1
    val usedHeight = used * rowHeight + (used - 1).coerceAtLeast(0) * gap
    layout(width, usedHeight.coerceAtLeast(constraints.minHeight)) {
      for ((placeable, px, py) in placed) placeable.place(px, py)
    }
  }
}
