package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.focus.touchOnly

/**
 * A game's screen, such as the focused game's on the lower screen: a slot as wide as its room at
 * [aspect], real black like a screen, with [picture], a screenshot, inside at its own shape. The
 * slot's size never depends on the picture, so nothing beside it moves as pictures change or load.
 * A game without a picture, or one that fails to load, stands its [cover] in the slot instead, at
 * the slot's height.
 *
 * @param description what accessibility services say for the picture.
 * @param onTap what a tap on the picture does, if anything.
 */
@Composable
fun ScreenSlot(
  picture: Any?,
  cover: CoverArt,
  modifier: Modifier = Modifier,
  aspect: Float = 4f / 3f,
  description: String? = null,
  onTap: (() -> Unit)? = null,
) {
  Box(modifier.fillMaxWidth().aspectRatio(aspect), contentAlignment = Alignment.CenterStart) {
    Screen(picture, cover, Modifier.matchParentSize(), description, onTap)
  }
}

/**
 * A game's screenshots, as on its Game page's lower screen: the one [shown] in a screen slot at
 * [platform]'s own screen shape, as large as its room allows, and beside it up to three of
 * [pictures] small, to touch to show one, with where the shown one is among them. A tap on the
 * large one shows the next. A game without any stands its [cover] in the slot.
 *
 * @param description what accessibility services say for the picture at each index.
 * @param tag the large picture's test tag.
 */
@Composable
fun ScreenGallery(
  pictures: List<Any>,
  shown: Int,
  onShow: (Int) -> Unit,
  cover: CoverArt,
  platform: PlatformSlug?,
  modifier: Modifier = Modifier,
  description: (Int) -> String? = { null },
  tag: String? = null,
) {
  val aspect = PlatformLook.of(platform).screenAspect
  val current = shown.coerceIn(0, (pictures.size - 1).coerceAtLeast(0))
  BoxWithConstraints(modifier) {
    val strip = pictures.size > 1
    val room = if (strip) maxWidth - ThumbnailWidth - Space.l else maxWidth
    val height = minOf(room / aspect, maxHeight)
    Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
      Screen(
        pictures.getOrNull(current),
        cover,
        Modifier.size(height * aspect, height)
          .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        description(current),
        onTap = { onShow((current + 1) % pictures.size) }.takeIf { strip },
      )
      if (strip) {
        // A window of three around the shown one.
        val first = (current - 1).coerceIn(0, (pictures.size - Thumbnails).coerceAtLeast(0))
        Column(
          Modifier.width(ThumbnailWidth),
          verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
          for (index in first until minOf(first + Thumbnails, pictures.size)) {
            Screen(
              pictures[index],
              cover,
              Modifier.fillMaxWidth()
                .aspectRatio(aspect)
                // The others are dimmed, so the shown one reads as the one above.
                .alpha(if (index == current) 1f else DimmedThumbnail),
              description(index),
              onTap = { onShow(index) },
            )
          }
          Text(
            "${current + 1} of ${pictures.size}",
            role = TextRole.Small,
            quiet = true,
            maxLines = 1,
          )
        }
      }
    }
  }
}

/** A screen of [modifier]'s size: [picture] fitted on black, or [cover] standing in its place. */
@Composable
private fun Screen(
  picture: Any?,
  cover: CoverArt,
  modifier: Modifier,
  description: String?,
  onTap: (() -> Unit)?,
) {
  // Each picture loads afresh, so another's never shows in its place.
  key(picture) {
    val painter = picture?.let { rememberAsyncImagePainter(it) }
    val state = painter?.state?.collectAsState()?.value
    val loaded = state is AsyncImagePainter.State.Success
    // A picture already in memory shows at once; one that loads fades in over the cover.
    val shown by animateFloatAsState(if (loaded) 1f else 0f, Design.motion.arrive(Durations.SlotIn))
    val tap = if (onTap != null) Modifier.touchOnly(onTap = onTap) else Modifier
    Box(modifier.then(tap)) {
      // The cover stands in until the picture is up, and in its place for good when there's none
      // or it fails, and still turns the gallery when tapped.
      val coming = painter != null && state !is AsyncImagePainter.State.Error
      if (shown < 1f) {
        BoxWithConstraints(
          // While the picture comes, accessibility services hear only what it's of.
          Modifier.matchParentSize()
            .then(if (coming) Modifier.clearAndSetSemantics {} else Modifier),
          contentAlignment = Alignment.CenterStart,
        ) {
          Cover(cover, maxHeight)
        }
      }
      if (coming) {
        Box(
          Modifier.matchParentSize()
            .clearAndSetSemantics { description?.let { contentDescription = it } }
            .graphicsLayer { alpha = shown }
            .clip(Shapes.cover)
            // A screen is black whatever the theme.
            .background(Color.Black),
        ) {
          Image(
            painter,
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Fit,
          )
        }
      }
    }
  }
}

/** How many screenshots a [ScreenGallery] shows small at once. */
private const val Thumbnails = 3

/** How wide a [ScreenGallery]'s small screenshots are. */
private val ThumbnailWidth: Dp = 116.dp

/** How much a [ScreenGallery]'s small screenshots that aren't shown fade. */
private const val DimmedThumbnail = 0.45f
