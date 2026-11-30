package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.transformations
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.input.Action
import kotlin.math.sqrt

/**
 * A platform's tile, like a photograph of its hardware lying on a ground in the hardware's tone:
 * the picture at [art], its URL, large in the middle, with its [name] and [facts], such as how many
 * games it holds and how many are on the device, under it as a caption. Focus lifts the hardware
 * off the ground with the tile. When there's no picture, as when the server has none for the
 * platform, the name is set large in its place. In a grid it takes the cell's width.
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
  val metrics = Design.metrics
  val colors = Design.colors
  val look = PlatformLook.of(platform)
  val ground = colors.tile(look.tone)
  val interactions = remember { MutableInteractionSource() }
  val focused by interactions.collectIsFocusedAsState()
  val lift = liftProgress(focused)
  val context = LocalPlatformContext.current
  val painter = art?.let {
    rememberAsyncImagePainter(
      remember(it, context) {
        ImageRequest.Builder(context).data(it).transformations(TrimMargin).build()
      },
    )
  }
  val state = painter?.state?.collectAsState()?.value
  // Without a picture, the name is set large where it would be, with the facts under it.
  val typeset = painter == null || state is AsyncImagePainter.State.Error
  Column(
    modifier
      .widthIn(min = metrics.tileWidth)
      .fillMaxWidth()
      .focusItem(
        key,
        lift = Lift.Object,
        interactionSource = interactions,
        onConfirm = onConfirm,
        description = description ?: listOfNotNull(name, facts).joinToString(", "),
        onAction = onAction,
      )
      .background(ground, Shapes.control)
      .background(Glow(colors.glow(ground)), Shapes.control)
      .height(metrics.platformTileHeight)
      // Less inset at the end, where the name is ragged, so a name like "Nintendo GameCube" fits.
      .padding(start = Space.m, top = Space.m, end = Space.s, bottom = Space.m),
    verticalArrangement = Arrangement.Bottom,
  ) {
    if (typeset) {
      BasicText(
        name,
        Modifier.weight(1f, fill = false),
        style =
          Design.type[TextRole.Item].copy(
            color = lerp(ground, colors.ink, 0.72f),
            lineHeight = 1.08.em,
          ),
        maxLines = 3,
        autoSize =
          TextAutoSize.StepBased(
            minFontSize = Design.type[TextRole.Item].fontSize,
            maxFontSize = Design.type[TextRole.Title].fontSize,
          ),
      )
    } else {
      Box(Modifier.weight(1f).fillMaxWidth().padding(top = Space.xs, bottom = Space.s)) {
        val success = state as? AsyncImagePainter.State.Success
        if (success != null) {
          Hardware(success.painter, lift, Modifier.matchParentSize())
        }
      }
      Text(name, role = TextRole.Item, maxLines = 2)
    }
    if (facts != null) Text(facts, role = TextRole.Small, quiet = true, maxLines = 1)
  }
}

/**
 * A platform's hardware drawn large, as the subject of its lower screen: the picture at [art], its
 * URL, on a band of the hardware's tone like its tile's, running edge to edge along the top of the
 * [LowerPage]. Without a picture, its [name] is set large in its place. Accessibility services skip
 * it, since the name is said under it.
 */
@Composable
fun PlatformBand(name: String, platform: PlatformSlug, art: Any?, modifier: Modifier = Modifier) {
  val colors = Design.colors
  val ground = colors.tile(PlatformLook.of(platform).tone)
  val context = LocalPlatformContext.current
  val painter = art?.let {
    rememberAsyncImagePainter(
      remember(it, context) {
        ImageRequest.Builder(context).data(it).transformations(TrimMargin).build()
      },
    )
  }
  val state = painter?.state?.collectAsState()?.value
  val still = remember { mutableFloatStateOf(0f) }
  Box(
    modifier
      .bleed(top = true)
      .fillMaxWidth()
      .height(Design.metrics.platformBandHeight)
      .clearAndSetSemantics {}
      .background(ground)
      .background(Glow(colors.glow(ground)))
      .padding(horizontal = Design.metrics.pageMargin, vertical = Space.xl),
    contentAlignment = Alignment.Center,
  ) {
    when {
      painter == null || state is AsyncImagePainter.State.Error ->
        Text(
          PlatformLook.of(platform).shortName ?: name,
          role = TextRole.Display,
          color = lerp(ground, colors.ink, 0.72f),
          maxLines = 2,
        )
      state is AsyncImagePainter.State.Success ->
        Hardware(state.painter, still, Modifier.fillMaxSize())
    }
  }
}

/** Light falling on the middle of a platform tile's picture, from above, fading to its edges. */
private data class Glow(val light: Color) : ShaderBrush() {
  override fun createShader(size: Size): Shader =
    RadialGradientShader(
      center = Offset(size.width / 2, size.height * 0.36f),
      radius = size.maxDimension * 0.62f,
      colors = listOf(light, light.copy(alpha = 0f)),
    )
}

/** The light that falls on a platform tile's [ground]. */
private fun DesignColors.glow(ground: Color): Color =
  if (isDark) lerp(ground, ink, 0.16f) else lerp(ground, Color.White, 0.42f)

/**
 * The hardware in [picture] in the middle of the room, with its shadow on the ground under it,
 * rising by [lift]. Wide hardware is drawn as much smaller as keeps its area near a square's, so a
 * pad doesn't loom over a handheld.
 */
@Composable
private fun Hardware(picture: Painter, lift: State<Float>, modifier: Modifier = Modifier) {
  val shadow = Design.colors.lift.far.color.copy(alpha = 1f)
  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val aspect = picture.intrinsicSize.let { it.width / it.height }.takeIf { it > 0f } ?: 1f
    val height = minOf(maxHeight, maxWidth * HardwareWidth / aspect, maxHeight / sqrt(aspect))
    val width = height * aspect
    Box(Modifier.size(width, height)) {
      // The shadow is the hardware's own shape, blurred and dropped onto the ground. Its layer has
      // room around the hardware for the blur, which a layer clips to its bounds.
      Box(
        Modifier.requiredSize(width + ShadowRoom * 2, height + ShadowRoom * 2)
          .graphicsLayer {
            val p = lift.value
            translationY = (ShadowDrop + ShadowDropLifted * p).toPx()
            alpha = 0.55f - 0.15f * p
          }
          .blur(ShadowBlur * (1f + lift.value), BlurredEdgeTreatment.Unbounded)
          .padding(ShadowRoom)
          .paint(
            picture,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(shadow, BlendMode.SrcIn),
          ),
      )
      Box(
        Modifier.matchParentSize()
          .graphicsLayer { translationY = -HardwareRise.toPx() * lift.value }
          .paint(picture, contentScale = ContentScale.FillBounds),
      )
    }
  }
}

/** The most of the tile's width the hardware takes. */
private const val HardwareWidth = 0.8f

private val ShadowDrop = 3.dp
private val ShadowDropLifted = 4.dp
private val ShadowBlur = 3.dp
private val ShadowRoom = 24.dp
private val HardwareRise = 3.dp

/**
 * A collection on a shelf, as a stack of up to three of its [covers], [height] high: the first
 * whole at the front, and the others behind it stepping out to its end, each darker. Its [name] and
 * [facts] are always under the shelf's front, since the stack names nothing itself. Focus lifts the
 * front cover off the shelf. While its [covers] load, a quiet placeholder stands in front; a
 * collection with none has a cover made for it there.
 *
 * @param description what accessibility services say for it, its name and facts by default.
 */
@Composable
fun CollectionStack(
  key: String,
  name: String,
  covers: List<CoverArt>?,
  height: Dp,
  modifier: Modifier = Modifier,
  facts: String? = null,
  description: String? = null,
  onConfirm: (() -> Unit)? = null,
  onAction: (Action) -> Boolean = { false },
) {
  val interactions = remember { MutableInteractionSource() }
  val focused by interactions.collectIsFocusedAsState()
  val pressed by interactions.collectIsPressedAsState()
  val width = stackWidth(height)
  val shown = covers?.take(3)?.ifEmpty { listOf(CoverArt(name, null, "Collection")) }
  Layout(
    content = {
      if (shown == null) {
        PlaceholderCover(height)
      } else {
        Stack(shown, height, width, focused, pressed)
      }
      CoverLabel(name, facts)
    },
    modifier =
      modifier.focusItem(
        key,
        lift = Lift.None,
        interactionSource = interactions,
        onConfirm = onConfirm,
        description = description ?: listOfNotNull(name, facts).joinToString(", "),
        onAction = onAction,
      ),
    measurePolicy = standingPolicy(height, width, kept = false),
  )
}

/**
 * The [covers] of a stack, [height] high in [width], all in the front cover's box, as one pile of
 * boxes: the first at the front, which lifts while [focused] and sinks while [pressed], and each
 * behind it reaching [StackStep] further past the front's end.
 */
@Composable
private fun Stack(
  covers: List<CoverArt>,
  height: Dp,
  width: Dp,
  focused: Boolean,
  pressed: Boolean,
) {
  val shapes = LocalCoverShapes.current
  val aspect =
    remember(covers.first(), shapes) {
      reservedAspect(covers.first(), shapes).coerceAtMost(StackCoverAspect)
    }
  Layout(
    content = {
      // The front last, so it draws over the rest.
      for (index in covers.indices.reversed()) {
        val look =
          if (index == 0) {
            Modifier.lift(focused, Lift.Object, Shapes.cover, pressed)
          } else {
            Modifier.drawWithContent {
              drawContent()
              drawRect(Color.Black, alpha = StackShade * index)
            }
          }
        Cover(covers[index], height, look, aspect = aspect)
      }
    },
    modifier = Modifier.size(width, height),
  ) { measurables, constraints ->
    val step = StackStep.roundToPx()
    val most =
      Constraints(
        maxWidth = (height * StackCoverAspect).roundToPx(),
        maxHeight = height.roundToPx(),
      )
    val placeables = measurables.map { it.measure(most) }
    layout(constraints.maxWidth, constraints.maxHeight) {
      placeables.forEachIndexed { order, placeable ->
        val index = placeables.lastIndex - order
        placeable.place(step * index, constraints.maxHeight - placeable.height)
      }
    }
  }
}

/** How wide a [CollectionStack] [height] high is, so a grid can lay it out. */
fun stackWidth(height: Dp): Dp = height * StackCoverAspect + StackStep * 2

/** The widest a stack's cover gets, for its height. */
private const val StackCoverAspect = 1.02f

/** How far each cover behind a stack's front steps out to its end. */
private val StackStep = 20.dp

/** How much darker each cover behind a stack's front is. */
private const val StackShade = 0.2f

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

/** A quiet stand-in for a platform's tile that isn't known yet. */
@Composable
fun PlaceholderTile(modifier: Modifier = Modifier) {
  val metrics = Design.metrics
  Box(
    modifier
      .size(metrics.tileWidth, metrics.platformTileHeight)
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
 * A quiet stand-in for a line of text in [role] that isn't known yet: as high as the line, so the
 * line takes its place without moving what's under it.
 */
@Composable
fun PlaceholderText(role: TextRole, modifier: Modifier = Modifier, width: Dp = 160.dp) {
  Box(modifier.clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
    // An empty line of the role's, for its height.
    Text(" ", role = role, maxLines = 1)
    PlaceholderLine(width)
  }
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
