package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import dev.sargunv.handheld.ui.input.PadButton
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.fail

/** A face button's letter sits in the middle of its ring, by its ink. */
@OptIn(ExperimentalTestApi::class)
class ButtonGlyphTest {
  @Test
  fun aFaceButtonsLetterIsInTheMiddleOfItsRing() = runComposeUiTest {
    val faces = listOf(PadButton.A, PadButton.B, PadButton.X, PadButton.Y)
    setContent {
      CompositionLocalProvider(LocalDensity provides Density(ThorDensity)) {
        DesignScreen {
          for (button in faces) Box(Modifier.testTag(button.name)) { ButtonGlyph(button) }
        }
      }
    }
    val off = faces.mapNotNull { button ->
      val pixels = onNodeWithTag(button.name).captureToImage().toPixelMap()
      val background = pixels[0, 0]
      val y = pixels.height / 2
      val drawn = (0 until pixels.width).map { x -> pixels[x, y].differsFrom(background) }
      // Across the middle: the ring's left side, a gap, the letter, a gap, the ring's right side.
      val ringLeft =
        drawn.indexOf(true).let { start -> (start until drawn.size).first { !drawn[it] } }
      val ringRight = drawn.lastIndexOf(true).let { end -> (end downTo 0).first { !drawn[it] } }
      val letterLeft = (ringLeft until ringRight).first { drawn[it] }
      val letterRight = (ringRight downTo ringLeft).first { drawn[it] }
      val left = letterLeft - ringLeft
      val right = ringRight - letterRight
      if (abs(left - right) > 1) "${button.name}: $left px left of the letter, $right px right"
      else null
    }
    if (off.isNotEmpty()) fail(off.joinToString("\n"))
  }

  private fun Color.differsFrom(other: Color) =
    abs(red - other.red) + abs(green - other.green) + abs(blue - other.blue) > 0.15f

  private companion object {
    /** The Thor's upper screen, 369 dpi. */
    const val ThorDensity = 369f / 160f
  }
}
