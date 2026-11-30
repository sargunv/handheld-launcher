package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

/**
 * Text in a [role], which sets its size and weight, in ink, or in the quiet color when [quiet], for
 * what's secondary, such as facts and the names of fields.
 *
 * @param color overrides the color with one of [Design.colors], such as [DesignColors.fail] for
 *   what failed.
 * @param maxLines cuts the text off with an ellipsis after this many lines.
 */
@Composable
fun Text(
  text: String,
  modifier: Modifier = Modifier,
  role: TextRole = TextRole.Body,
  quiet: Boolean = false,
  color: Color = Color.Unspecified,
  maxLines: Int = Int.MAX_VALUE,
  textAlign: TextAlign? = null,
) {
  Text(AnnotatedString(text), modifier, role, quiet, color, maxLines, textAlign)
}

/** [Text] with spans, such as a link's. */
@Composable
fun Text(
  text: AnnotatedString,
  modifier: Modifier = Modifier,
  role: TextRole = TextRole.Body,
  quiet: Boolean = false,
  color: Color = Color.Unspecified,
  maxLines: Int = Int.MAX_VALUE,
  textAlign: TextAlign? = null,
) {
  StyledText(text, Design.type[role], modifier, quiet, color, maxLines, textAlign)
}

/** [Text] in one of the design's own styles, such as [DesignType.button]. */
@Composable
internal fun StyledText(
  text: String,
  style: TextStyle,
  modifier: Modifier = Modifier,
  color: Color = Color.Unspecified,
  maxLines: Int = Int.MAX_VALUE,
) {
  StyledText(AnnotatedString(text), style, modifier, color = color, maxLines = maxLines)
}

@Composable
private fun StyledText(
  text: AnnotatedString,
  style: TextStyle,
  modifier: Modifier = Modifier,
  quiet: Boolean = false,
  color: Color = Color.Unspecified,
  maxLines: Int = Int.MAX_VALUE,
  textAlign: TextAlign? = null,
) {
  val colors = Design.colors
  val shown =
    when {
      color.isSpecified -> color
      quiet -> colors.quiet
      else -> colors.ink
    }
  var shownStyle = style.copy(color = shown)
  if (textAlign != null) shownStyle = shownStyle.copy(textAlign = textAlign)
  BasicText(
    text,
    modifier,
    style = shownStyle,
    maxLines = maxLines,
    overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
  )
}
