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
 * What a piece of text is, which sets its size, weight and color. Screens pick a role, never a
 * size. The sizes are at the reference screen; [DesignScreen] scales them with the screen.
 */
enum class TextRole {
  /** A page's name in its header. */
  PageTitle,
  /** A shelf's name on its front, or a section's over its items, quiet. */
  ShelfTitle,
  /** Running text, such as a summary. */
  Body,
  /** Facts about something, joined with " · ", quiet. */
  Facts,
  /** A game's name on its page. */
  GameTitle,
  /** A section's heading within a page, such as About. */
  SectionTitle,
  /** What a button hint does. */
  Hint,
  /** The focused cover's title under it. */
  LabelTitle,
  /** The focused cover's facts under its title, quiet. */
  LabelFacts,
  /** The title of what the lower screen describes. */
  LowerTitle,
  /** A button's label. */
  Button,
  /** A row's or a tile's name. */
  ItemTitle,
  /** A setting's value or a row's detail at its end, quiet. */
  Value,
  /** One short line under a setting, or a tile's facts, quiet. */
  Detail,
  /** A controller button's name, inside its outline. */
  Glyph,
  /** A tab's name, the same whether or not it's selected. */
  Tab,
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

  private fun style(size: TextUnit, weight: Int = 400, lineHeight: Float = 1.25f) =
    base.copy(
      fontSize = size,
      fontWeight = FontWeight(weight),
      lineHeight = lineHeight.em,
    )

  private val styles: Map<TextRole, TextStyle> =
    mapOf(
      TextRole.PageTitle to style(20.sp, 500, 1.2f),
      TextRole.ShelfTitle to style(14.sp, 500),
      TextRole.Body to style(15.sp, lineHeight = 1.5f),
      TextRole.Facts to style(14.sp),
      TextRole.GameTitle to style(36.sp, 500, 1.1f),
      TextRole.SectionTitle to style(15.sp, 500),
      TextRole.Hint to style(13.sp),
      TextRole.LabelTitle to style(15.sp, 500),
      TextRole.LabelFacts to style(12.5.sp),
      TextRole.LowerTitle to style(26.sp, 500, 1.15f),
      TextRole.Button to style(16.sp, 600, 1.2f),
      TextRole.ItemTitle to style(15.sp, 500),
      TextRole.Value to style(15.sp),
      TextRole.Detail to style(12.5.sp),
      TextRole.Glyph to style(12.sp, 600, 1f),
      TextRole.Tab to style(18.sp, 500, 1.2f),
    )

  /** The style of [role]. */
  operator fun get(role: TextRole): TextStyle = styles.getValue(role)

  /** The text a screen gets when it doesn't pick a role. */
  val default: TextStyle
    get() = get(TextRole.Body)
}

/** Whether [role] shows in the quiet color by default. */
internal val TextRole.isQuiet: Boolean
  get() =
    when (this) {
      TextRole.ShelfTitle,
      TextRole.Facts,
      TextRole.Hint,
      TextRole.LabelFacts,
      TextRole.Value,
      TextRole.Detail -> true
      else -> false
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
