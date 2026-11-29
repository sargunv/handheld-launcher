package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import dev.sargunv.handheld.ui.input.FacePosition
import dev.sargunv.handheld.ui.input.PadButton
import dev.sargunv.handheld.ui.input.label
import kotlin.math.roundToInt

/**
 * A controller [button] drawn as it looks on the device, as in a hint: a face button's letter in a
 * circle, a shoulder button's in its bumper, Select and Start in a small pill, and a d-pad
 * direction as a cross with that arm pressed. Accessibility services read the button's name.
 *
 * @param axis for a d-pad direction, presses its opposite too, for a hint that goes both ways, such
 *   as Up and Down to scroll.
 */
@Composable
fun ButtonGlyph(button: PadButton, modifier: Modifier = Modifier, axis: Boolean = false) {
  when (button) {
    PadButton.A,
    PadButton.B,
    PadButton.X,
    PadButton.Y -> FaceGlyph(button.label, modifier)
    PadButton.L1 -> ShoulderGlyph(button.label, LeftShoulder, modifier)
    PadButton.R1 -> ShoulderGlyph(button.label, RightShoulder, modifier)
    PadButton.Select,
    PadButton.Start -> PillGlyph(button.label, modifier)
    PadButton.DpadUp,
    PadButton.DpadDown ->
      if (axis) DPadGlyph("Up or down", setOf(FacePosition.North, FacePosition.South), modifier)
      else DPadGlyph(button.label, setOf(button.position), modifier)
    PadButton.DpadLeft,
    PadButton.DpadRight ->
      if (axis) DPadGlyph("Left or right", setOf(FacePosition.West, FacePosition.East), modifier)
      else DPadGlyph(button.label, setOf(button.position), modifier)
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

/**
 * A d-pad's cross with the arms toward [pressed] filled, out from its middle, and the rest only a
 * faint outline, so the pressed arms are what reads at hint size.
 */
@Composable
private fun DPadGlyph(name: String, pressed: Set<FacePosition>, modifier: Modifier) {
  val color = Design.colors.quiet
  Canvas(modifier.size(DPadSize).semantics { text = AnnotatedString(name) }) {
    val stroke = GlyphStroke.toPx()
    val s = size.minDimension
    val arm = s * 0.38f
    val near = (s - arm) / 2
    val far = (s + arm) / 2
    val mid = s / 2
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
    drawPath(
      cross,
      color.copy(alpha = color.alpha * RestingArms),
      style = Stroke(stroke, join = StrokeJoin.Round),
    )
    val radius = CornerRadius(stroke)
    fun fill(topLeft: Offset, size: Size) = drawRoundRect(color, topLeft, size, radius)
    val vertical = setOf(FacePosition.North, FacePosition.South)
    val horizontal = setOf(FacePosition.West, FacePosition.East)
    when {
      // Both arms of an axis are one bar through the middle.
      pressed == vertical -> fill(Offset(near, 0f), Size(arm, s))
      pressed == horizontal -> fill(Offset(0f, near), Size(s, arm))
      else ->
        for (position in pressed) {
          when (position) {
            FacePosition.North -> fill(Offset(near, 0f), Size(arm, mid))
            FacePosition.South -> fill(Offset(near, mid), Size(arm, s - mid))
            FacePosition.West -> fill(Offset(0f, near), Size(mid, arm))
            FacePosition.East -> fill(Offset(mid, near), Size(s - mid, arm))
          }
        }
    }
  }
}

/** Where a d-pad direction's arm is. */
private val PadButton.position: FacePosition
  get() =
    when (this) {
      PadButton.DpadUp -> FacePosition.North
      PadButton.DpadDown -> FacePosition.South
      PadButton.DpadLeft -> FacePosition.West
      else -> FacePosition.East
    }

/**
 * [text] in the glyph role, at [fontSize] if given, placed so its capitals sit on the middle of its
 * bounds. The font's ascent and descent aren't even about its capitals, so centring the line box
 * would set them low.
 */
@Composable
internal fun CapCentered(
  text: String,
  modifier: Modifier,
  color: Color = Color.Unspecified,
  fontSize: TextUnit = TextUnit.Unspecified,
) {
  val style =
    Design.type[TextRole.Glyph].let {
      if (fontSize.isSpecified) it.copy(fontSize = fontSize) else it
    }
  val shown = if (color.isSpecified) color else Design.colors.ink
  Layout({ BasicText(text, style = style.copy(color = shown), maxLines = 1) }, modifier) {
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
private val DPadSize = FaceSize

/** How much of the glyph color an unpressed d-pad arm's outline takes. */
private const val RestingArms = 0.3f

// A bumper is rounder at its outer top corner.
private val ShoulderOuter: Dp = 9.dp
private val ShoulderInner: Dp = 4.dp
private val LeftShoulder =
  RoundedCornerShape(ShoulderOuter, ShoulderInner, ShoulderInner, ShoulderInner)
private val RightShoulder =
  RoundedCornerShape(ShoulderInner, ShoulderOuter, ShoulderInner, ShoulderInner)
