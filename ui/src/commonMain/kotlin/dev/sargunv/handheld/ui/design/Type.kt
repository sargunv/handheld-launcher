package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.sargunv.handheld.ui.design.resources.Res
import dev.sargunv.handheld.ui.design.resources.familjen_grotesk
import org.jetbrains.compose.resources.Font

/**
 * How big a piece of text is, from five sizes, which also set its weight, tracking and line height.
 * Screens pick a role, never a size, and [Text]'s `quiet` for what's secondary. The sizes are at
 * the reference screen; [DesignScreen] scales them with the screen.
 */
enum class TextRole {
  /** 34: a game's title on its page, the lower screen's title. */
  Display,
  /** 22: the current platform in the header, a game's name on the lower screen, a page's title. */
  Title,
  /** 16: items, tabs, focused labels, tile names and section headings. */
  Item,
  /** 14: running text, facts and values. */
  Body,
  /** 12: shelf names, hints, glyphs and the names of fields. */
  Small,
}

/** The type styles, one per [TextRole], set in Familjen Grotesk with tabular numbers. */
@Immutable
class DesignType internal constructor(family: FontFamily) {
  private val base =
    TextStyle(
      fontFamily = family,
      fontWeight = FontWeight.Normal,
      fontFeatureSettings = "tnum",
      lineHeightStyle =
        LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

  private fun style(size: TextUnit, weight: Int, lineHeight: Float, tracking: Float = 0f) =
    base.copy(
      fontSize = size,
      fontWeight = FontWeight(weight),
      lineHeight = lineHeight.em,
      letterSpacing = tracking.em,
    )

  private val styles: Map<TextRole, TextStyle> =
    mapOf(
      TextRole.Display to style(34.sp, 500, 1.08f, -0.012f),
      TextRole.Title to style(22.sp, 500, 1.15f, -0.005f),
      TextRole.Item to style(16.sp, 500, 1.25f),
      TextRole.Body to style(14.sp, 400, 1.45f),
      TextRole.Small to style(12.sp, 500, 1.25f, 0.005f),
    )

  /** The style of [role]. */
  operator fun get(role: TextRole): TextStyle = styles.getValue(role)

  /** A button's label: an [TextRole.Item], heavier. */
  internal val button: TextStyle = get(TextRole.Item).copy(fontWeight = FontWeight.SemiBold)

  /** A controller button's name inside its outline: a [TextRole.Small], heavier and set solid. */
  internal val glyph: TextStyle =
    get(TextRole.Small).copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.em)

  /** The text a screen gets when it doesn't pick a role. */
  val default: TextStyle
    get() = get(TextRole.Body)
}

@Composable
internal fun rememberDesignType(): DesignType {
  // One variable font, instanced at each weight the roles use.
  val regular = Font(Res.font.familjen_grotesk, FontWeight.Normal)
  val medium = Font(Res.font.familjen_grotesk, FontWeight.Medium)
  val semiBold = Font(Res.font.familjen_grotesk, FontWeight.SemiBold)
  val bold = Font(Res.font.familjen_grotesk, FontWeight.Bold)
  return remember(regular, medium, semiBold, bold) {
    DesignType(FontFamily(regular, medium, semiBold, bold))
  }
}
