package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter

/**
 * An image that isn't a cover, such as a game's screenshot, from [model], its URL or file: as large
 * as fits its room at the image's own shape. Until it loads, a quiet stand-in of [aspect] holds its
 * place; one that fails to load stays the stand-in.
 *
 * @param description what accessibility services say for it; null when it's decoration.
 */
@Composable
fun Picture(
  model: Any,
  modifier: Modifier = Modifier,
  description: String? = null,
  aspect: Float = 4f / 3f,
) {
  val painter = rememberAsyncImagePainter(model)
  val state = painter.state.collectAsState().value
  // The painter draws from the start, since it loads at the size it's drawn at.
  PictureFrame(painter, state is AsyncImagePainter.State.Success, modifier, description, aspect)
}

/** A [Picture] of an image already in memory, such as a page of a manual. */
@Composable
fun Picture(bitmap: ImageBitmap, modifier: Modifier = Modifier, description: String? = null) {
  val painter = remember(bitmap) { BitmapPainter(bitmap) }
  PictureFrame(painter, true, modifier, description, bitmap.width.toFloat() / bitmap.height)
}

@Composable
private fun PictureFrame(
  painter: Painter,
  loaded: Boolean,
  modifier: Modifier,
  description: String?,
  fallbackAspect: Float,
) {
  val aspect =
    painter
      .takeIf { loaded }
      ?.intrinsicSize
      ?.takeIf { it.width > 0f && it.height > 0f }
      ?.let { it.width / it.height } ?: fallbackAspect
  Box(
    modifier.aspectRatio(aspect).clip(Shapes.cover).clearAndSetSemantics {
      description?.let { contentDescription = it }
    },
  ) {
    if (!loaded) Box(Modifier.matchParentSize().background(Design.colors.line))
    Image(
      painter,
      contentDescription = null,
      modifier = Modifier.matchParentSize(),
      contentScale = ContentScale.Fit,
    )
  }
}

/**
 * A small square image beside a row's text, such as an achievement's badge, [size] on a side, from
 * [model], its URL; a quiet square until it loads or when there's none.
 */
@Composable
fun Thumbnail(model: Any?, modifier: Modifier = Modifier, size: Dp = ThumbnailSize) {
  Box(modifier.size(size).clip(Shapes.cover).background(Design.colors.line)) {
    if (model != null) {
      Image(
        rememberAsyncImagePainter(model),
        contentDescription = null,
        modifier = Modifier.matchParentSize(),
        contentScale = ContentScale.Crop,
      )
    }
  }
}

private val ThumbnailSize = 40.dp
