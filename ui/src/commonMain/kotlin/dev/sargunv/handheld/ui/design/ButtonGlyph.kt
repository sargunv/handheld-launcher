package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.input.FacePosition
import dev.sargunv.handheld.ui.input.PadButton
import dev.sargunv.handheld.ui.input.label
import kotlin.math.roundToInt

/**
 * A controller [button] drawn as it looks on the device, as in a hint: a face button's letter in a
 * circle, a shoulder button's or trigger's in its bumper, Select and Start in a small pill, and a
 * d-pad direction as a cross with that arm pressed. Accessibility services read the button's name.
 *
 * @param axis for a d-pad direction, presses its opposite too, for a hint that goes both ways, such
 *   as Up and Down to scroll.
 * @param pressed draws the button held down, filled with ink, as when a finger presses its hint.
 */
@Composable
fun ButtonGlyph(
  button: PadButton,
  modifier: Modifier = Modifier,
  axis: Boolean = false,
  pressed: Boolean = false,
) {
  when (button) {
    PadButton.A,
    PadButton.B,
    PadButton.X,
    PadButton.Y -> OutlinedGlyph(button.label, CircleShape, pressed, modifier, FaceSize)
    PadButton.L1,
    PadButton.L2 -> OutlinedGlyph(button.label, LeftShoulder, pressed, modifier, ShoulderSize)
    PadButton.R1,
    PadButton.R2 -> OutlinedGlyph(button.label, RightShoulder, pressed, modifier, ShoulderSize)
    PadButton.Select,
    PadButton.Start ->
      OutlinedGlyph(button.label, Shapes.pill, pressed, modifier, padding = Space.s)
    PadButton.DpadUp,
    PadButton.DpadDown ->
      if (axis) {
        DPadGlyph("Up or down", setOf(FacePosition.North, FacePosition.South), pressed, modifier)
      } else {
        DPadGlyph(button.label, setOf(button.position), pressed, modifier)
      }
    PadButton.DpadLeft,
    PadButton.DpadRight ->
      if (axis) {
        DPadGlyph("Left or right", setOf(FacePosition.West, FacePosition.East), pressed, modifier)
      } else {
        DPadGlyph(button.label, setOf(button.position), pressed, modifier)
      }
  }
}

/**
 * A button's [name] in its outline of [shape], [size], or as wide as its name with [padding] at its
 * sides and [PillHeight] high. Pressed, the outline fills with ink and the name turns to the ink's
 * text color.
 */
@Composable
private fun OutlinedGlyph(
  name: String,
  shape: Shape,
  pressed: Boolean,
  modifier: Modifier,
  size: DpSize? = null,
  padding: Dp = 0.dp,
) {
  val colors = Design.colors
  Box(
    modifier
      .then(if (pressed) Modifier.background(colors.ink, shape) else Modifier)
      .border(GlyphStroke, if (pressed) colors.ink else colors.quiet, shape)
      .padding(horizontal = padding),
  ) {
    CapCentered(
      name,
      if (size != null) Modifier.size(size) else Modifier.height(PillHeight),
      color = if (pressed) colors.onInk else Color.Unspecified,
    )
  }
}

/**
 * A d-pad's cross with the arms toward [arms] filled, out from its middle, and the rest only a
 * faint outline, so the pressed arms are what reads at hint size. [pressed] draws it in ink.
 */
@Composable
private fun DPadGlyph(
  name: String,
  arms: Set<FacePosition>,
  pressed: Boolean,
  modifier: Modifier,
) {
  val color = if (pressed) Design.colors.ink else Design.colors.quiet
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
      arms == vertical -> fill(Offset(near, 0f), Size(arm, s))
      arms == horizontal -> fill(Offset(0f, near), Size(s, arm))
      else ->
        for (position in arms) {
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
 * [text] in the glyph role, placed so its capitals sit on the middle of its bounds. The font's
 * ascent and descent aren't even about its capitals, so centring the line box would set them low,
 * and a letter's sides aren't even about its advance, so centring that would set an A to the left:
 * across, it's the ink that's centred.
 */
@Composable
internal fun CapCentered(text: String, modifier: Modifier, color: Color = Color.Unspecified) {
  val style = Design.type.glyph
  val measurer = rememberTextMeasurer()
  Layout({ StyledText(text, style, color = color, maxLines = 1) }, modifier) {
    measurables,
    constraints ->
    val label = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
    val width = maxOf(constraints.minWidth, label.width)
    val height = maxOf(constraints.minHeight, label.height)
    val capHeight = style.fontSize.toPx() * CapHeight
    val baseline = (height + capHeight) / 2
    val ink =
      measurer.measure(text, style, maxLines = 1).getPathForRange(0, text.length).getBounds()
    val left = width / 2f - ink.center.x
    layout(width, height) {
      label.place(left.roundToInt(), (baseline - label[FirstBaseline]).roundToInt())
    }
  }
}

/** Familjen Grotesk's cap height, in ems: its OS/2 table's 780 of 1200 units. */
private const val CapHeight = 780f / 1200f

/** The outlines' weight, about the strokes of the glyph role's letters. */
private val GlyphStroke = 1.25.dp

private val FaceSize = DpSize(20.dp, 20.dp)
private val ShoulderWidth = 26.dp
private val ShoulderHeight = 18.dp
private val ShoulderSize = DpSize(ShoulderWidth, ShoulderHeight)
private val PillHeight = 18.dp
private val DPadSize = 20.dp

/** How much of the glyph color an unpressed d-pad arm's outline takes. */
private const val RestingArms = 0.3f

// A bumper is rounder at its outer top corner.
private val ShoulderOuter: Dp = 9.dp
private val ShoulderInner: Dp = 4.dp
private val LeftShoulder =
  RoundedCornerShape(ShoulderOuter, ShoulderInner, ShoulderInner, ShoulderInner)
private val RightShoulder =
  RoundedCornerShape(ShoulderInner, ShoulderOuter, ShoulderInner, ShoulderInner)
