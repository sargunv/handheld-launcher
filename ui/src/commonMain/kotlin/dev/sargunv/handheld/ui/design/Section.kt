package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.ui.focus.touchOnly

/**
 * A section of a page that scrolls through several, such as a game's About and Saves: its [title]
 * as a heading, with a quiet [fact] about it at the line's end, such as "12 of 40 unlocked", then
 * its [content]. Sections stack [Space.xxl] apart.
 *
 * @param onTap opens the page the section sums up, such as Saves' history, on a tap, without moving
 *   the controller's focus, which has another way there.
 */
@Composable
fun Section(
  title: String,
  modifier: Modifier = Modifier,
  fact: String? = null,
  onTap: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(
    modifier
      .fillMaxWidth()
      .then(if (onTap != null) Modifier.touchOnly(onTap = onTap) else Modifier),
    verticalArrangement = Arrangement.spacedBy(Space.s),
  ) {
    Row(
      Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(Space.m),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(title, Modifier.weight(1f).semantics { heading() }, role = TextRole.Item)
      if (fact != null) Text(fact, role = TextRole.Body, quiet = true, maxLines = 1)
    }
    content()
  }
}
