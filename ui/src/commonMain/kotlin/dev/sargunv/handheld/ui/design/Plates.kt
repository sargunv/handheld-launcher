package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * Draws this element as a plate, a solid bar fixed along a page's edge that the page's content
 * passes under: the plate's fill, its lit edge on the side toward the content, and the shadow it
 * casts onto the content there, which is why the content disappears at the edge. A plate [below]
 * the content faces up, as the hints do; one above it faces down.
 */
@Composable
internal fun Modifier.plate(below: Boolean): Modifier {
  val colors = Design.colors
  val stage = LocalStage.current
  return drawBehind {
    val edgeY = if (below) 0f else size.height
    cast(colors.cast, edgeY, PlateCast.toPx(), down = !below)
    drawRect(stage.furniture(colors, colors.plate))
    val line = 1.dp.toPx()
    drawRect(
      colors.edge,
      topLeft = Offset(0f, if (below) 0f else size.height - line),
      size = Size(size.width, line),
    )
  }
}

/**
 * Draws this element as a plate along the screen's start edge, as a side menu is: the plate's fill,
 * its lit edge on the side toward the screen, and the one shadow it casts onto what's beside it.
 */
@Composable
internal fun Modifier.sidePlate(): Modifier {
  val colors = Design.colors
  val stage = LocalStage.current
  return drawBehind {
    val reach = SideCast.toPx()
    val cast = colors.cast
    drawRect(
      Brush.horizontalGradient(
        0f to cast.copy(alpha = cast.alpha * 0.62f),
        0.35f to cast.copy(alpha = cast.alpha * 0.24f),
        1f to cast.copy(alpha = 0f),
        startX = size.width,
        endX = size.width + reach,
      ),
      topLeft = Offset(size.width, 0f),
      size = Size(reach, size.height),
    )
    drawRect(stage.furniture(colors, colors.plate))
    val line = 1.dp.toPx()
    drawRect(colors.edge, topLeft = Offset(size.width - line, 0f), size = Size(line, size.height))
  }
}

/**
 * Draws a shelf's front behind this element: a solid strip [height] high, [top] down from the
 * element's top and across its whole width, lit along its top edge, with the shadow it casts on the
 * ground under it. What stands on the shelf stands on the strip's top edge.
 */
@Composable
internal fun Modifier.shelfFront(top: Dp, height: Dp): Modifier {
  val colors = Design.colors
  val stage = LocalStage.current
  return drawBehind {
    val y = top.toPx()
    val h = height.toPx()
    cast(colors.cast, y + h, ShelfCast.toPx(), down = true)
    drawRect(stage.furniture(colors, colors.shelf), Offset(0f, y), Size(size.width, h))
    drawRect(colors.edge, Offset(0f, y), Size(size.width, min(1.dp.toPx(), h)))
  }
}

/**
 * The soft shadow an edge at [edgeY] casts [reach] up, or [down], across the width: darkest at the
 * edge, fading out.
 */
private fun DrawScope.cast(color: Color, edgeY: Float, reach: Float, down: Boolean) {
  val end = if (down) edgeY + reach else edgeY - reach
  drawRect(
    Brush.verticalGradient(
      0f to color.copy(alpha = color.alpha * 0.62f),
      0.35f to color.copy(alpha = color.alpha * 0.24f),
      1f to color.copy(alpha = 0f),
      startY = edgeY,
      endY = end,
    ),
    topLeft = Offset(0f, min(edgeY, end)),
    size = Size(size.width, reach),
  )
}

private val PlateCast = 14.dp
private val ShelfCast = 11.dp
private val SideCast = 24.dp

/** The plate along the top of a page with tabs or neighbors, for L and R. */
internal val TopPlateHeight = 48.dp
