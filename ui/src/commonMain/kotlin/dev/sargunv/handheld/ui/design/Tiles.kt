package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.input.Action

/**
 * A platform's tile, in its hardware's tone: its [name], and [facts] such as how many games it
 * holds and how many are on the device. In a grid it takes the cell's width.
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
  description: String? = null,
  onConfirm: (() -> Unit)? = null,
  onAction: (Action) -> Boolean = { false },
) {
  Tile(
    key,
    name,
    facts,
    Design.colors.tile(PlatformLook.of(platform).tone),
    modifier,
    description,
    onConfirm,
    onAction,
  )
}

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
  Tile(key, name, facts, Design.colors.raised, modifier, description, onConfirm, onAction)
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
    verticalArrangement = Arrangement.spacedBy(Space.xxs, Alignment.Bottom),
  ) {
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
