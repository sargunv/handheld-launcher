package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.input.Action

/**
 * A game in a list, such as the download queue: its cover, small, then its title over its [facts],
 * and a [status] at its end, such as how far its download has got. Like a [ListRow], it rests on
 * the ground, and a raised surface rises under it when it's focused.
 *
 * @param key the row's focus key; see [focusItem].
 * @param failed shows the status in the failure color, for what failed.
 * @param showsProgress shows a bar under the facts: [progress] along it, or the track alone while
 *   that isn't known.
 * @param description what accessibility services say for it, its text by default.
 */
@Composable
fun GameRow(
  key: String,
  art: CoverArt,
  facts: String,
  modifier: Modifier = Modifier,
  status: String? = null,
  failed: Boolean = false,
  showsProgress: Boolean = false,
  progress: Float? = null,
  mark: CoverMark? = null,
  description: String? = null,
  onConfirm: (() -> Unit)? = null,
  onAction: (Action) -> Boolean = { false },
) {
  Row(
    modifier
      .fillMaxWidth()
      .focusItem(key, onConfirm = onConfirm, description = description, onAction = onAction)
      .heightIn(min = 72.dp)
      .padding(horizontal = RowInset, vertical = Space.s),
    horizontalArrangement = Arrangement.spacedBy(Space.l),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // The covers take one width, so the titles line up whatever each box's shape.
    Row(Modifier.width(RowCoverWidth), horizontalArrangement = Arrangement.Center) {
      Cover(art, RowCoverHeight, mark = mark)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Text(art.title, role = TextRole.Item, maxLines = 1)
      Text(facts, role = TextRole.Body, quiet = true, maxLines = 1)
      if (showsProgress) ProgressBar(progress, Modifier.padding(top = Space.xs))
    }
    if (status != null) {
      Text(
        status,
        role = TextRole.Body,
        color = if (failed) Design.colors.fail else Design.colors.quiet,
        // What failed, over why.
        maxLines = 2,
        textAlign = TextAlign.End,
      )
    }
  }
}

/** The room between a row's edge and its text, so a list's text lines up with the page's margin. */
internal val RowInset = 16.dp

private val RowCoverHeight = 56.dp

private val RowCoverWidth = 56.dp
