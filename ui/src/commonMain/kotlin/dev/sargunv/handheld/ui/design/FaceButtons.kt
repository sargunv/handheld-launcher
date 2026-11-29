package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sargunv.handheld.ui.input.FacePosition
import dev.sargunv.handheld.ui.input.PadButton
import dev.sargunv.handheld.ui.input.label

/**
 * The four face buttons in their diamond, drawn large as their glyphs are, with each where
 * [positions] puts it. The [confirm] button is filled in ink and the [back] one ringed in it, each
 * named beside it, out from the diamond.
 *
 * @param description what accessibility services say for the picture; without it, they skip it.
 */
@Composable
fun FaceButtons(
  positions: Map<FacePosition, PadButton>,
  confirm: PadButton,
  back: PadButton,
  modifier: Modifier = Modifier,
  description: String? = null,
) {
  val order = FacePosition.entries.filter { it in positions }
  val named = listOf(confirm to "Confirm", back to "Back").filter { it.first in positions.values }
  Layout(
    content = {
      for (position in order) {
        val button = positions.getValue(position)
        FaceButton(button, confirm = button == confirm, back = button == back)
      }
      for ((button, name) in named) {
        Text(name, role = if (button == confirm) TextRole.ItemTitle else TextRole.Facts)
      }
    },
    modifier =
      modifier.clearAndSetSemantics {
        if (description != null) contentDescription = description
      },
  ) { measurables, _ ->
    val loose = Constraints()
    val buttons = measurables.take(order.size).map { it.measure(loose) }
    val names = measurables.drop(order.size).map { it.measure(loose) }
    val size = ButtonSize.roundToPx()
    val reach = (ButtonSize * Reach).roundToPx()
    val gap = Space.s.roundToPx()
    val where = named.map { (button, _) -> positions.entries.first { it.value == button }.key }
    // The diamond stays in the middle: each side has room for the widest name on either side.
    val across = where.indices.filter { where[it].horizontal }.maxOfOrNull { names[it].width } ?: 0
    val upDown =
      where.indices.filter { !where[it].horizontal }.maxOfOrNull { names[it].height } ?: 0
    val sideX = if (across > 0) across + gap else 0
    val sideY = if (upDown > 0) upDown + gap else 0
    val diamond = 2 * reach + size
    val width = diamond + 2 * sideX
    val height = diamond + 2 * sideY
    val cx = width / 2
    val cy = height / 2
    fun centre(position: FacePosition) =
      when (position) {
        FacePosition.North -> cx to cy - reach
        FacePosition.South -> cx to cy + reach
        FacePosition.East -> cx + reach to cy
        FacePosition.West -> cx - reach to cy
      }
    layout(width, height) {
      for ((i, position) in order.withIndex()) {
        val (x, y) = centre(position)
        buttons[i].place(x - size / 2, y - size / 2)
      }
      for ((i, name) in names.withIndex()) {
        val (x, y) = centre(where[i])
        val half = size / 2 + gap
        when (where[i]) {
          FacePosition.North -> name.place(x - name.width / 2, y - half - name.height)
          FacePosition.South -> name.place(x - name.width / 2, y + half)
          FacePosition.East -> name.place(x + half, y - name.height / 2)
          FacePosition.West -> name.place(x - half - name.width, y - name.height / 2)
        }
      }
    }
  }
}

/**
 * A face button as its glyph is drawn, at [ButtonSize]: filled if it [confirm]s, ringed in ink if
 * it goes [back].
 */
@Composable
private fun FaceButton(button: PadButton, confirm: Boolean, back: Boolean) {
  val colors = Design.colors
  val ring =
    when {
      confirm || back -> colors.ink
      else -> colors.quiet
    }
  Box(
    Modifier.size(ButtonSize)
      .then(if (confirm) Modifier.background(colors.ink, CircleShape) else Modifier)
      .border(if (confirm || back) EmphasisStroke else Stroke, ring, CircleShape),
  ) {
    CapCentered(
      button.label,
      Modifier.size(ButtonSize),
      color = if (confirm) colors.onInk else if (back) colors.ink else colors.quiet,
      fontSize = LetterSize,
    )
  }
}

private val FacePosition.horizontal: Boolean
  get() = this == FacePosition.East || this == FacePosition.West

private val ButtonSize = 56.dp
private val LetterSize = 24.sp

/** How far each button's middle is from the diamond's, in button widths. */
private const val Reach = 0.95f

/** The outlines: a hint glyph's weight at this size, and heavier for the button that goes back. */
private val Stroke = 2.dp
private val EmphasisStroke = 3.dp
