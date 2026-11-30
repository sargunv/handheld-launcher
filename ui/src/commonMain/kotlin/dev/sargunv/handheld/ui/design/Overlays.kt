package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The mark over a running game while it runs fast: two arrowheads on a dark plate, which reads over
 * any picture. Place it in a corner. Accessibility services read it as [description].
 */
@Composable
fun FastForwardMark(modifier: Modifier = Modifier, description: String = "Fast forward") {
  val ink = Design.colors.onArt
  Box(
    modifier
      .clearAndSetSemantics { contentDescription = description }
      .background(Color.Black.copy(alpha = 0.5f), Shapes.pill)
      .padding(horizontal = Space.m, vertical = Space.s),
  ) {
    Canvas(Modifier.size(22.dp, 14.dp)) {
      val gap = 2.dp.toPx()
      val head = (size.width - gap) / 2
      for (start in listOf(0f, head + gap)) {
        val arrow =
          Path().apply {
            moveTo(start, 0f)
            lineTo(start + head, size.height / 2)
            lineTo(start, size.height)
            close()
          }
        drawPath(arrow, ink)
      }
    }
  }
}

/**
 * A short message that comes and goes over the screen without taking focus, such as an unlocked
 * achievement: its [title] over a [detail], on a small raised panel. Accessibility services read it
 * as it appears.
 *
 * @param tag its test tag.
 */
@Composable
fun ToastPanel(
  title: String,
  modifier: Modifier = Modifier,
  detail: String? = null,
  tag: String? = null,
) {
  val colors = Design.colors
  Column(
    modifier
      .widthIn(max = 560.dp)
      .then(if (tag != null) Modifier.testTag(tag) else Modifier)
      .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
      .liftShadow(colors.lift, Shapes.panel)
      .background(colors.raised, Shapes.panel)
      .padding(horizontal = Space.l, vertical = Space.m),
    verticalArrangement = Arrangement.spacedBy(Space.xxs),
  ) {
    Text(title, role = TextRole.Item)
    if (detail != null) Text(detail, role = TextRole.Body, quiet = true)
  }
}
