package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import dev.sargunv.handheld.ui.focus.FocusLazyRow
import dev.sargunv.handheld.ui.focus.focusItem

/**
 * A grid's A–Z jump: [label] over a row of [letters], inset as a list's rows are, so it lines up
 * with the rows around it in a menu. The row scrolls with focus, so a whole alphabet fits any
 * screen. Each letter's focus key is `$key:<letter>`, and confirming one calls [onJump] with it.
 */
@Composable
fun LetterJump(
  key: String,
  letters: List<Char>,
  onJump: (Char) -> Unit,
  modifier: Modifier = Modifier,
  label: String = "Jump to",
) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    Text(label, Modifier.padding(horizontal = RowInset), role = TextRole.Detail, maxLines = 1)
    FocusLazyRow(
      Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = RowInset - LetterInset),
      horizontalArrangement = Arrangement.spacedBy(Space.xxs),
    ) {
      items(letters, key = { it }) { letter ->
        Box(
          Modifier.focusItem(
              "$key:$letter",
              lift = Lift.Surface,
              onConfirm = { onJump(letter) },
              role = Role.Button,
            )
            .size(ControlHeight),
          contentAlignment = Alignment.Center,
        ) {
          Text(letter.toString(), role = TextRole.ItemTitle, maxLines = 1)
        }
      }
    }
  }
}

// How far a letter's text sits in from its cell's edge, so the first letter lines up with a row's
// title above it.
private val LetterInset = (ControlHeight - Space.l) / 2
