package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.focus.touchOnly

/**
 * A row with a picture at its start, such as a save state's slot with the game as it was saved: the
 * [picture], small, then its [title] over its [detail]. Without a picture, its frame stays empty.
 * Like a [ListRow], it rests on the ground, and a raised surface rises under it when it's focused.
 *
 * @param key the row's focus key; see [focusItem].
 * @param enabled whether confirming does something now. Accessibility services say when it doesn't;
 *   it still takes focus.
 */
@Composable
fun PictureRow(
  key: String,
  title: String,
  picture: ImageBitmap?,
  modifier: Modifier = Modifier,
  detail: String? = null,
  enabled: Boolean = true,
  onConfirm: (() -> Unit)? = null,
) {
  Row(
    modifier
      .fillMaxWidth()
      .then(if (enabled) Modifier else Modifier.semantics { disabled() })
      .focusItem(
        key,
        onConfirm = onConfirm?.takeIf { enabled },
        role = Role.Button.takeIf { onConfirm != null },
      )
      .heightIn(min = 64.dp)
      .padding(horizontal = RowInset, vertical = Space.s),
    horizontalArrangement = Arrangement.spacedBy(Space.m),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    PictureFrame(picture, Modifier.width(RowPictureWidth))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
      Text(
        title,
        role = TextRole.Item,
        color = if (enabled) Design.colors.ink else Design.colors.quiet,
        maxLines = 1,
      )
      if (detail != null) Text(detail, role = TextRole.Body, quiet = true, maxLines = 1)
    }
  }
}

/**
 * A picture over its [title] and [detail], for touch on the lower screen, such as a save state's
 * slot: a tap calls [onTap], and with no [onTap] it does nothing. It never takes focus. [marked]
 * outlines it as the one the upper screen has focused, and says so to accessibility services.
 * Without a picture, its frame stays empty. In a row it takes the width it's given.
 */
@Composable
fun PictureTile(
  title: String,
  picture: ImageBitmap?,
  modifier: Modifier = Modifier,
  detail: String? = null,
  marked: Boolean = false,
  onTap: (() -> Unit)? = null,
) {
  val colors = Design.colors
  Column(
    modifier
      .semantics(mergeDescendants = true) { selected = marked }
      .then(
        if (onTap != null) Modifier.touchOnly(indication = pressWash(), onTap = onTap)
        else Modifier,
      )
      .then(if (marked) Modifier.border(2.dp, colors.ink, Shapes.control) else Modifier)
      .background(colors.raised, Shapes.control)
      .padding(Space.s),
    verticalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    PictureFrame(picture, Modifier.fillMaxWidth())
    Text(title, role = TextRole.Item, maxLines = 1)
    if (detail != null) Text(detail, role = TextRole.Body, quiet = true, maxLines = 1)
  }
}

/** A 4:3 frame that fits [picture] inside it, quiet when there's none. */
@Composable
private fun PictureFrame(picture: ImageBitmap?, modifier: Modifier) {
  Box(
    modifier
      .aspectRatio(PictureAspect)
      .clip(Shapes.cover)
      .background(Design.colors.line.copy(alpha = 0.6f)),
    contentAlignment = Alignment.Center,
  ) {
    if (picture != null) {
      Image(
        picture,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

private const val PictureAspect = 4f / 3f

private val RowPictureWidth = 72.dp
