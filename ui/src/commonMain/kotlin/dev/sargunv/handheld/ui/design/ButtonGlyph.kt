package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.input.FacePosition
import dev.sargunv.handheld.ui.input.PadButton
import dev.sargunv.handheld.ui.input.label
import kotlin.math.roundToInt

/**
 * A controller [button] drawn as it looks on the device, as in a hint: a face button's letter in a
 * circle, a shoulder button's in its bumper, Select and Start in a small pill, and a d-pad
 * direction as a cross with that arm pressed. Accessibility services read the button's name.
 */
@Composable
fun ButtonGlyph(button: PadButton, modifier: Modifier = Modifier) {
  when (button) {
    PadButton.A,
    PadButton.B,
    PadButton.X,
    PadButton.Y -> FaceGlyph(button.label, modifier)
    PadButton.L1 -> ShoulderGlyph(button.label, LeftShoulder, modifier)
    PadButton.R1 -> ShoulderGlyph(button.label, RightShoulder, modifier)
    PadButton.Select,
    PadButton.Start -> PillGlyph(button.label, modifier)
    PadButton.DpadUp -> DPadGlyph(button.label, FacePosition.North, modifier)
    PadButton.DpadDown -> DPadGlyph(button.label, FacePosition.South, modifier)
    PadButton.DpadLeft -> DPadGlyph(button.label, FacePosition.West, modifier)
    PadButton.DpadRight -> DPadGlyph(button.label, FacePosition.East, modifier)
  }
}

@Composable
private fun FaceGlyph(name: String, modifier: Modifier) {
  Box(modifier.size(FaceSize).border(GlyphStroke, Design.colors.quiet, CircleShape)) {
    CapCentered(name, Modifier.size(FaceSize))
  }
}

@Composable
private fun ShoulderGlyph(name: String, shape: RoundedCornerShape, modifier: Modifier) {
  Box(
    modifier.size(ShoulderWidth, ShoulderHeight).border(GlyphStroke, Design.colors.quiet, shape),
  ) {
    CapCentered(name, Modifier.size(ShoulderWidth, ShoulderHeight))
  }
}

@Composable
private fun PillGlyph(name: String, modifier: Modifier) {
  Box(
    modifier
      .height(PillHeight)
      .border(GlyphStroke, Design.colors.quiet, Shapes.pill)
      .padding(horizontal = Space.s),
  ) {
    CapCentered(name, Modifier.height(PillHeight))
  }
}

/** A d-pad's cross, outlined, with the arm toward [pressed] filled. */
@Composable
private fun DPadGlyph(name: String, pressed: FacePosition, modifier: Modifier) {
  val color = Design.colors.quiet
  Canvas(modifier.size(DPadSize).semantics { text = AnnotatedString(name) }) {
    val stroke = GlyphStroke.toPx()
    val s = size.minDimension
    val arm = s * 0.38f
    val near = (s - arm) / 2
    val far = (s + arm) / 2
    val inset = stroke / 2
    val lo = inset
    val hi = s - inset
    val cross =
      Path().apply {
        moveTo(near, lo)
        lineTo(far, lo)
        lineTo(far, near)
        lineTo(hi, near)
        lineTo(hi, far)
        lineTo(far, far)
        lineTo(far, hi)
        lineTo(near, hi)
        lineTo(near, far)
        lineTo(lo, far)
        lineTo(lo, near)
        lineTo(near, near)
        close()
      }
    val (topLeft, armSize) =
      when (pressed) {
        FacePosition.North -> Offset(near, lo) to Size(arm, near - lo)
        FacePosition.South -> Offset(near, far) to Size(arm, hi - far)
        FacePosition.West -> Offset(lo, near) to Size(near - lo, arm)
        FacePosition.East -> Offset(far, near) to Size(hi - far, arm)
      }
    drawRoundRect(color, topLeft, armSize, CornerRadius(stroke / 2))
    drawPath(cross, color, style = Stroke(stroke, join = StrokeJoin.Round))
  }
}

/**
 * [text] in the glyph role, placed so its capitals sit on the middle of its bounds. The font's
 * ascent and descent aren't even about its capitals, so centring the line box would set them low.
 */
@Composable
internal fun CapCentered(text: String, modifier: Modifier, color: Color = Color.Unspecified) {
  val style = Design.type[TextRole.Glyph]
  Layout({ Text(text, role = TextRole.Glyph, color = color, maxLines = 1) }, modifier) {
    measurables,
    constraints ->
    val label = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
    val width = maxOf(constraints.minWidth, label.width)
    val height = maxOf(constraints.minHeight, label.height)
    val capHeight = style.fontSize.toPx() * CapHeight
    val baseline = (height + capHeight) / 2
    layout(width, height) {
      label.place((width - label.width) / 2, (baseline - label[FirstBaseline]).roundToInt())
    }
  }
}

/** Familjen Grotesk's cap height, in ems: its OS/2 table's 780 of 1200 units. */
private const val CapHeight = 780f / 1200f

/** The outlines' weight, about the strokes of the glyph role's letters. */
private val GlyphStroke = 1.25.dp

private val FaceSize = 20.dp
private val ShoulderWidth = 26.dp
private val ShoulderHeight = 18.dp
private val PillHeight = 18.dp
private val DPadSize = 17.dp

// A bumper is rounder at its outer top corner.
private val ShoulderOuter: Dp = 9.dp
private val ShoulderInner: Dp = 4.dp
private val LeftShoulder =
  RoundedCornerShape(ShoulderOuter, ShoulderInner, ShoulderInner, ShoulderInner)
private val RightShoulder =
  RoundedCornerShape(ShoulderInner, ShoulderOuter, ShoulderInner, ShoulderInner)
