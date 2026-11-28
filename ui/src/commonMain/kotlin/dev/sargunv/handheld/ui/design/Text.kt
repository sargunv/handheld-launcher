package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

/**
 * Text in a [role], which sets its size, weight and color.
 *
 * @param color overrides the role's color with one of [Design.colors], such as [DesignColors.fail]
 *   for what failed.
 * @param maxLines cuts the text off with an ellipsis after this many lines.
 */
@Composable
fun Text(
  text: String,
  modifier: Modifier = Modifier,
  role: TextRole = TextRole.Body,
  color: Color = Color.Unspecified,
  maxLines: Int = Int.MAX_VALUE,
  textAlign: TextAlign? = null,
) {
  Text(AnnotatedString(text), modifier, role, color, maxLines, textAlign)
}

/** [Text] with spans, such as a link's. */
@Composable
fun Text(
  text: AnnotatedString,
  modifier: Modifier = Modifier,
  role: TextRole = TextRole.Body,
  color: Color = Color.Unspecified,
  maxLines: Int = Int.MAX_VALUE,
  textAlign: TextAlign? = null,
) {
  val colors = Design.colors
  val shown =
    when {
      color.isSpecified -> color
      role.isQuiet -> colors.quiet
      else -> colors.ink
    }
  var style = Design.type[role].copy(color = shown)
  if (textAlign != null) style = style.copy(textAlign = textAlign)
  BasicText(
    text,
    modifier,
    style = style,
    maxLines = maxLines,
    overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
  )
}
