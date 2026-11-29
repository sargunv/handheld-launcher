package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

/**
 * A handheld controller, drawn simply: a d-pad, a screen, and four face buttons named where they
 * sit, [north], [east], [south] and [west]. The face button named [marked] is filled in ink, and
 * when [markedLabel] is given, a key under the picture says what the mark means, such as "Confirm".
 *
 * @param description what accessibility services say for the picture; without it, they skip it.
 */
@Composable
fun ControllerPicture(
  north: String,
  east: String,
  south: String,
  west: String,
  modifier: Modifier = Modifier,
  marked: String? = null,
  markedLabel: String? = null,
  description: String? = null,
) {
  val colors = Design.colors
  Column(
    modifier.clearAndSetSemantics { if (description != null) contentDescription = description },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Row(
      Modifier.size(BodyWidth, BodyHeight)
        .background(colors.raised, RoundedCornerShape(BodyHeight / 2))
        .padding(horizontal = Space.xl, vertical = Space.l),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      DPad()
      Box(
        Modifier.fillMaxHeight()
          .weight(1f)
          .padding(horizontal = Space.l)
          .background(colors.ground, Shapes.control)
          .border(1.dp, colors.line, Shapes.control),
      )
      Box(Modifier.size(ClusterSize)) {
        FaceButton(north, north == marked, Modifier.align(Alignment.TopCenter))
        FaceButton(east, east == marked, Modifier.align(Alignment.CenterEnd))
        FaceButton(south, south == marked, Modifier.align(Alignment.BottomCenter))
        FaceButton(west, west == marked, Modifier.align(Alignment.CenterStart))
      }
    }
    if (marked != null && markedLabel != null) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(Modifier.size(10.dp).background(colors.ink, Shapes.dot))
        Text(markedLabel, role = TextRole.Facts, maxLines = 1)
      }
    }
  }
}

@Composable
private fun DPad() {
  val line = Design.colors.line
  Box(Modifier.size(ClusterSize), contentAlignment = Alignment.Center) {
    Box(Modifier.size(ClusterSize * 0.84f, ArmWidth).background(line, Shapes.control))
    Box(Modifier.size(ArmWidth, ClusterSize * 0.84f).background(line, Shapes.control))
  }
}

@Composable
private fun FaceButton(name: String, marked: Boolean, modifier: Modifier) {
  val colors = Design.colors
  Box(
    modifier
      .size(ButtonSize)
      .background(if (marked) colors.ink else colors.ground, Shapes.dot)
      .border(1.dp, if (marked) colors.ink else colors.line, Shapes.dot),
    contentAlignment = Alignment.Center,
  ) {
    Text(name, role = TextRole.Glyph, color = if (marked) colors.onInk else colors.ink)
  }
}

private val BodyWidth = 340.dp
private val BodyHeight = 132.dp
private val ClusterSize = 80.dp
private val ButtonSize = 28.dp
private val ArmWidth = 24.dp
