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

/**
 * A section of a page that scrolls through several, such as a game's About and Saves: its [title]
 * as a heading, with a quiet [fact] about it at the line's end, such as "12 of 40 unlocked", then
 * its [content]. Sections stack [Space.xxl] apart.
 */
@Composable
fun Section(
  title: String,
  modifier: Modifier = Modifier,
  fact: String? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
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
