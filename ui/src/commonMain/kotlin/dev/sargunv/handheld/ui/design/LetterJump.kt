package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import dev.sargunv.handheld.ui.focus.focusItem
import kotlin.math.ceil
import kotlin.math.floor

/**
 * A grid's A–Z jump: [label] over [letters], inset as a list's rows are, so it lines up with the
 * rows around it in a menu. The letters wrap onto as many lines as the width needs, each as full as
 * the others, so all of them show on any screen and up and down move between the lines. Each
 * letter's focus key is `$key:<letter>`, and confirming one calls [onJump] with it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LetterJump(
  key: String,
  letters: List<Char>,
  onJump: (Char) -> Unit,
  modifier: Modifier = Modifier,
  label: String = "Jump to",
) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    Text(
      label,
      Modifier.padding(horizontal = RowInset),
      role = TextRole.Body,
      quiet = true,
      maxLines = 1,
    )
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = RowInset - LetterInset)) {
      val gap = Space.xxs
      val fits = floor((maxWidth + gap) / (ControlHeight + gap)).toInt().coerceAtLeast(1)
      val lines = ceil(letters.size / fits.toFloat()).toInt().coerceAtLeast(1)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
        maxItemsInEachRow = ceil(letters.size / lines.toFloat()).toInt().coerceAtLeast(1),
      ) {
        for (letter in letters) {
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
            Text(letter.toString(), role = TextRole.Item, maxLines = 1)
          }
        }
      }
    }
  }
}

// How far a letter's text sits in from its cell's edge, so the first letter lines up with a row's
// title above it.
private val LetterInset = (ControlHeight - Space.l) / 2
