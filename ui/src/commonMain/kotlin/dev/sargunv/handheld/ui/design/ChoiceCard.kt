package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.focusItem

/**
 * One of a few large choices side by side, such as which copy of a save to keep: its [title], over
 * [facts] about it, one a line, and a [mark] that sets it apart, such as "Newer". It's a tile on
 * the raised surface, which lifts while focused, and confirming chooses it.
 *
 * @param key the card's focus key; see [focusItem].
 */
@Composable
fun ChoiceCard(
  key: String,
  title: String,
  facts: List<String>,
  onConfirm: () -> Unit,
  modifier: Modifier = Modifier,
  mark: String? = null,
) {
  val colors = Design.colors
  Column(
    modifier
      .widthIn(min = 220.dp)
      .focusItem(key, lift = Lift.Object, onConfirm = onConfirm)
      .background(if (LocalOnPanel.current) colors.raisedOnPanel else colors.raised, Shapes.control)
      .padding(Space.l),
    verticalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Text(title, Modifier.padding(bottom = Space.xs), role = TextRole.SectionTitle, maxLines = 1)
    for (fact in facts) Text(fact, role = TextRole.Facts, maxLines = 1)
    if (mark != null) Text(mark, role = TextRole.ItemTitle, maxLines = 1)
  }
}
