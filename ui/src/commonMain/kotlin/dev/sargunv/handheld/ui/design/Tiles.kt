package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.input.Action

/**
 * A platform's tile, in its hardware's tone: its [name], and [facts] such as how many games it
 * holds and how many are on the device, under a picture of its hardware from [art], its URL. While
 * there's no picture, as when the server has none for the platform, a few of its game cases stand
 * there instead. In a grid it takes the cell's width.
 *
 * @param description what accessibility services say for it, its name and facts by default.
 */
@Composable
fun PlatformTile(
  key: String,
  name: String,
  platform: PlatformSlug,
  modifier: Modifier = Modifier,
  facts: String? = null,
  art: Any? = null,
  description: String? = null,
  onConfirm: (() -> Unit)? = null,
  onAction: (Action) -> Boolean = { false },
) {
  val fill = Design.colors.tile(PlatformLook.of(platform).tone)
  Tile(key, name, facts, fill, modifier, description, onConfirm, onAction) {
    PlatformArt(art, platform, fill)
  }
}

/**
 * The hardware in [art], as large as fits the room above the tile's text, at its end; or
 * [platform]'s cases, when it has none or it fails to load. Nothing shows while it loads, so a tile
 * doesn't flash cases before its picture.
 */
@Composable
private fun BoxScope.PlatformArt(art: Any?, platform: PlatformSlug, fill: Color) {
  val painter = art?.let { rememberAsyncImagePainter(it) }
  val state = painter?.state?.collectAsState()?.value
  if (painter == null || state is AsyncImagePainter.State.Error) {
    Cases(platform, fill)
  } else {
    Image(
      painter,
      contentDescription = null,
      modifier = Modifier.matchParentSize(),
      alignment = Alignment.TopEnd,
      contentScale = ContentScale.Fit,
    )
  }
}

/**
 * Three of [platform]'s game cases standing at the end of the tile's picture, a step toward the ink
 * from the tile's [fill], at its boxes' shape: a quiet stand-in for a picture of its hardware.
 */
@Composable
private fun BoxScope.Cases(platform: PlatformSlug, fill: Color) {
  val aspect = PlatformLook.of(platform).boxAspect
  val colors = Design.colors
  val case = lerp(fill, colors.ink, 0.07f)
  val edge = lerp(fill, colors.ink, 0.16f)
  Row(
    Modifier.align(Alignment.TopEnd).fillMaxHeight(),
    horizontalArrangement = Arrangement.spacedBy(CaseGap),
    verticalAlignment = Alignment.Bottom,
  ) {
    for (height in CaseHeights) {
      Box(
        Modifier.fillMaxHeight(height)
          .aspectRatio(aspect)
          .background(case, Shapes.cover)
          .border(1.dp, edge, Shapes.cover),
      )
    }
  }
}

private val CaseGap = 3.dp

/** The cases' heights, as parts of the picture's. */
private val CaseHeights = listOf(0.86f, 1f, 0.86f)

/**
 * A collection's tile: its [name] and [facts], such as how many games it holds, on the raised
 * surface. In a grid it takes the cell's width.
 */
@Composable
fun CollectionTile(
  key: String,
  name: String,
  modifier: Modifier = Modifier,
  facts: String? = null,
  description: String? = null,
  onConfirm: (() -> Unit)? = null,
  onAction: (Action) -> Boolean = { false },
) {
  Tile(key, name, facts, Design.colors.raised, modifier, description, onConfirm, onAction) {}
}

@Composable
private fun Tile(
  key: String,
  name: String,
  facts: String?,
  fill: Color,
  modifier: Modifier,
  description: String?,
  onConfirm: (() -> Unit)?,
  onAction: (Action) -> Boolean,
  picture: @Composable BoxScope.() -> Unit,
) {
  val metrics = Design.metrics
  Column(
    modifier
      .widthIn(min = metrics.tileWidth)
      .fillMaxWidth()
      .focusItem(
        key,
        lift = Lift.Object,
        onConfirm = onConfirm,
        description = description ?: listOfNotNull(name, facts).joinToString(", "),
        onAction = onAction,
      )
      .background(fill, Shapes.control)
      .height(metrics.tileHeight)
      .padding(Space.m),
    verticalArrangement = Arrangement.spacedBy(Space.xxs),
  ) {
    // The picture takes the room the text leaves, so the two never meet.
    Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = Space.xs), content = picture)
    Text(name, role = TextRole.ItemTitle, maxLines = 2)
    if (facts != null) Text(facts, role = TextRole.Detail, maxLines = 2)
  }
}

/**
 * A quiet stand-in for a cover that isn't known yet, as before the first sync: the platform's box
 * shape, or a usual box's, [height] high. It doesn't move, so a waiting screen is still.
 */
@Composable
fun PlaceholderCover(height: Dp, modifier: Modifier = Modifier, platform: PlatformSlug? = null) {
  Box(
    modifier
      .size(height * PlatformLook.of(platform).boxAspect, height)
      .clip(Shapes.cover)
      .background(Design.colors.line.copy(alpha = 0.6f)),
  )
}

/** A quiet stand-in for a platform's or a collection's tile that isn't known yet. */
@Composable
fun PlaceholderTile(modifier: Modifier = Modifier) {
  val metrics = Design.metrics
  Box(
    modifier
      .size(metrics.tileWidth, metrics.tileHeight)
      .background(Design.colors.line.copy(alpha = 0.6f), Shapes.control),
  )
}

/** A quiet stand-in for a line of text that isn't known yet, [width] long. */
@Composable
fun PlaceholderLine(width: Dp, modifier: Modifier = Modifier) {
  Box(
    modifier.size(width, Space.m).background(Design.colors.line.copy(alpha = 0.6f), Shapes.pill),
  )
}

/**
 * How far something has come, such as a download: an ink bar along a quiet track. With no
 * [progress], as before a download knows its size, the track alone shows.
 */
@Composable
fun ProgressBar(progress: Float?, modifier: Modifier = Modifier) {
  Box(
    modifier.fillMaxWidth().height(4.dp).background(Design.colors.line, Shapes.pill),
  ) {
    if (progress != null) {
      Box(
        Modifier.fillMaxWidth(progress.coerceIn(0f, 1f))
          .height(4.dp)
          .background(Design.colors.ink, Shapes.pill),
      )
    }
  }
}
