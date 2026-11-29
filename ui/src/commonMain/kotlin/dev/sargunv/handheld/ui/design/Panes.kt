package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A page in two panes side by side, such as Settings' sections and the settings of the one focused.
 * [start] takes [startFraction] of the width and [end] the rest; each gets the modifier that sizes
 * it. The panes' edges sit so that the text of the [ListRow]s in them lines up with the page's
 * margin.
 */
@Composable
fun TwoPanes(
  modifier: Modifier = Modifier,
  startFraction: Float = 0.32f,
  start: @Composable (Modifier) -> Unit,
  end: @Composable (Modifier) -> Unit,
) {
  Row(
    modifier.padding(horizontal = Design.metrics.pageMargin - RowTextInset),
    horizontalArrangement = Arrangement.spacedBy(Space.xl),
  ) {
    start(Modifier.weight(startFraction).fillMaxHeight())
    end(Modifier.weight(1f - startFraction).fillMaxHeight())
  }
}

/**
 * How far a [ListRow]'s text sits in from its edge, for text beside rows, such as a note under a
 * list, to line up with theirs.
 */
val RowTextInset: Dp = 16.dp
