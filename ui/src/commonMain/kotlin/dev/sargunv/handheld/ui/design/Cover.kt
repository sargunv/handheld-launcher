package dev.sargunv.handheld.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.disk.DiskCache
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.focus.focusItem
import dev.sargunv.handheld.ui.input.Action
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import okio.Path.Companion.toPath

/**
 * What a cover shows: a game's box art from [url], or when it has none, a cover made for it from
 * its [title] and its [platform].
 *
 * @param platformName the platform's name, for the band of a made cover when the design has no
 *   short name for it.
 * @param region a made cover's region label, such as "Japan".
 */
@Immutable
data class CoverArt(
  val title: String,
  val platform: PlatformSlug?,
  val platformName: String,
  val url: Any? = null,
  val region: String? = null,
)

/** A game's state, as its cover shows it. */
@Immutable
sealed interface CoverMark {
  /** On the device: a light dot. */
  data object OnDevice : CoverMark

  /** Waiting in the download queue: a light ring. */
  data object Queued : CoverMark

  /** Downloading: a bar along the bottom, with the percentage when it's known. */
  data class Downloading(val progress: Float?) : CoverMark

  /** Its download failed: a mark in the failure color. */
  data object Failed : CoverMark

  /** A local game, which the server doesn't have. */
  data object NotOnServer : CoverMark
}

/**
 * Where covers keep the shape of each art they've loaded, width over height, by its URL, so a cover
 * whose art has loaded before is that shape from its first frame. The app gives one that outlives
 * it; without one, covers start from their platform's box shape.
 */
interface CoverShapes {
  /** The shape of the art at [url] when it last loaded, or null when it never has. */
  operator fun get(url: String): Float?

  /** Notes that the art at [url] loaded at [aspect]. */
  fun record(url: String, aspect: Float)

  companion object {
    /** Keeps nothing. */
    val None =
      object : CoverShapes {
        override fun get(url: String): Float? = null

        override fun record(url: String, aspect: Float) = Unit
      }
  }
}

/** The covers' shapes, which [Cover] reads and adds to. */
val LocalCoverShapes = staticCompositionLocalOf { CoverShapes.None }

/**
 * A game's cover, [height] high and as wide as its art for that height. It takes its size before
 * the art loads and keeps it, so nothing moves when the art comes: the [aspect] it's given, or the
 * shape the art had when it last loaded ([LocalCoverShapes]), or else the platform's box shape. Art
 * of another shape fills it. A cover too wide for the room shrinks to fit it. Until the art loads,
 * a quiet placeholder holds its place; without art, or when it fails to load, the cover is made for
 * the game.
 *
 * @param description what accessibility services say for it; null when its title is beside it.
 */
@Composable
fun Cover(
  art: CoverArt,
  height: Dp,
  modifier: Modifier = Modifier,
  mark: CoverMark? = null,
  description: String? = null,
  aspect: Float? = null,
) {
  val look = PlatformLook.of(art.platform)
  val painter = art.url?.let { rememberAsyncImagePainter(it) }
  val state = painter?.state?.collectAsState()?.value
  val loaded = state as? AsyncImagePainter.State.Success
  val shapes = LocalCoverShapes.current
  val url = art.url?.toString()
  val loadedAspect =
    loaded
      ?.painter
      ?.intrinsicSize
      ?.takeIf { it.height > 0f && it.width > 0f }
      ?.let {
        it.width / it.height
      }
  if (url != null && loadedAspect != null) SideEffect { shapes.record(url, loadedAspect) }
  // The shape the cover first took, which it keeps; the art's own shape shows from the next time.
  val reserved = remember(url, look) { reservedAspect(art, shapes) }
  val aspect = aspect ?: reserved
  Box(
    modifier.coverSize(aspect, height).clip(Shapes.cover).clearAndSetSemantics {
      description?.let { contentDescription = it }
    },
  ) {
    val generated = painter == null || state is AsyncImagePainter.State.Error
    val local = mark == CoverMark.NotOnServer
    when {
      // A made cover says it in its band; art needs a strip over it.
      generated ->
        GeneratedCover(art, band = NotOnServer.takeIf { local }, cornerMark = mark?.cornerSize)
      loaded == null -> Box(Modifier.matchParentSize().background(Design.colors.line))
    }
    if (painter != null) {
      Image(
        painter,
        contentDescription = null,
        modifier = Modifier.matchParentSize(),
        contentScale = ContentScale.Crop,
      )
    }
    if (mark != null && !(generated && local)) CoverMarkView(mark)
  }
}

/**
 * A [Cover] standing on its own, as on a game's page, with its contact shadow on the ground under
 * it, and its [card] under it, such as the game's catalogue card, as wide as the cover or
 * [CardWidth] if that's wider, within the room. On a short screen the cover shrinks so the card
 * still fits under it. When the page opened from the game's [CoverTile], the cover flies here from
 * the tile, and back as the page closes.
 */
@Composable
fun StandingCover(
  art: CoverArt,
  height: Dp,
  modifier: Modifier = Modifier,
  mark: CoverMark? = null,
  card: @Composable () -> Unit = {},
) {
  val colors = Design.colors
  val contact =
    if (colors.isDark) Color.Black.copy(alpha = 0.55f) else colors.cast.copy(alpha = 0.35f)
  val shadow =
    LiftShadow(far = ShadowLayer(18, -10, 10, colors.cast), near = ShadowLayer(2, 0, 1, contact))
  // The cover that opened the page, if one did, flies here from its shelf, and back as it closes.
  val stage = LocalStage.current
  val flight by rememberSaveable {
    mutableStateOf(stage?.focusFlight?.takeIf { it.title == art.title }?.key)
  }
  Layout(
    content = {
      Cover(
        art,
        height,
        Modifier.flight(flight, Durations.Open)
          .launchLift(subject = true)
          .liftShadow(shadow, Shapes.cover),
        mark,
      )
      Box { card() }
    },
    modifier = modifier,
  ) { measurables, constraints ->
    val gap = Space.xl.roundToPx()
    // The card keeps its room under the cover, which shrinks to leave it: the card is at least
    // [CardWidth] wide, and no taller wider.
    val narrowest = CardWidth.roundToPx().coerceAtMost(constraints.maxWidth)
    val cardHeight = measurables[1].maxIntrinsicHeight(narrowest)
    val coverRoom =
      if (constraints.hasBoundedHeight && cardHeight > 0) {
        (constraints.maxHeight - gap - cardHeight).coerceAtLeast(0)
      } else {
        constraints.maxHeight
      }
    val cover =
      measurables[0].measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = coverRoom))
    val cardWidth = max(cover.width, narrowest).coerceAtMost(constraints.maxWidth)
    val under = measurables[1].measure(Constraints(maxWidth = cardWidth))
    val height = cover.height + if (under.height > 0) gap + under.height else 0
    layout(max(cover.width, under.width), height) {
      cover.place(0, 0)
      under.place(0, cover.height + gap)
    }
  }
}

private val CardWidth = 220.dp

/** The shape a cover for [art] takes before its art loads: see [Cover]. */
internal fun reservedAspect(art: CoverArt, shapes: CoverShapes): Float =
  art.url?.toString()?.let { shapes[it] } ?: PlatformLook.of(art.platform).boxAspect

/** Sizes a cover: [height] high at [aspect], narrower and shorter when the room is narrower. */
private fun Modifier.coverSize(aspect: Float, height: Dp) = layout { measurable, constraints ->
  var h = height.roundToPx().coerceAtMost(constraints.maxHeight)
  var w = (h * aspect).roundToInt()
  if (w > constraints.maxWidth) {
    w = constraints.maxWidth
    h = (w / aspect).roundToInt()
  }
  val placeable = measurable.measure(Constraints.fixed(w, h))
  layout(w, h) { placeable.place(0, 0) }
}

/**
 * A cover made for a game without art, in its platform's box shape: a band in a deep platform tone
 * with the platform's name, a field in a color seeded from the title, with two soft circles, and
 * the title at the bottom. The same title always makes the same cover.
 *
 * @param band says this in the band in place of the platform's name.
 * @param cornerMark the size of a mark in the cover's bottom end corner, which the title keeps
 *   clear of.
 */
@Composable
fun GeneratedCover(
  art: CoverArt,
  modifier: Modifier = Modifier,
  band: String? = null,
  cornerMark: Dp? = null,
) {
  val look = PlatformLook.of(art.platform)
  val seed = remember(art.title) { titleHash(art.title) }
  val palette = remember(seed, look) { GeneratedPalette(seed, look.tone) }
  BoxWithConstraints(modifier.drawWithCache { onDrawBehind { drawGenerated(palette) } }) {
    // Text sizes are shares of the cover's height, so a cover looks the same at every size.
    val height = maxHeight
    // A cover given no room has nothing to draw its text at.
    if (height <= 0.dp || maxWidth <= 0.dp) return@BoxWithConstraints
    val density = LocalDensity.current
    fun share(fraction: Float) = with(density) { (height * fraction).toSp() }
    Layout(
      content = {
        CoverText(
          band ?: look.shortName ?: art.platformName,
          share(0.055f),
          600,
          palette.bandText,
          1,
        )
        CoverText(art.region.orEmpty(), share(0.05f), 500, palette.text.copy(alpha = 0.75f), 1)
        CoverText(art.title, share(titleSize(art.title, look.boxAspect)), 600, palette.text, 5)
      },
    ) { measurables, constraints ->
      val w = constraints.maxWidth
      val h = constraints.maxHeight
      val inset = (w * 0.08f).roundToInt()
      val band = (h * BandFraction).roundToInt()
      val field = h - band
      val loose = Constraints(maxWidth = (w - inset * 2).coerceAtLeast(0))
      val (platform, region, title) = measurables.map { it.measure(loose) }
      // The title sits above a corner mark that its lines would run into.
      val mark = cornerMark?.roundToPx() ?: 0
      val bottom = (field * 0.08f).roundToInt()
      val clear = if (inset + title.width > w - mark) maxOf(bottom, mark) else bottom
      layout(w, h) {
        platform.place(inset, (band - platform.height) / 2)
        region.place(inset, band + (field * 0.07f).roundToInt())
        title.place(inset, h - clear - title.height)
      }
    }
  }
}

/** Draws a made cover's band, its field and the field's two circles. */
private fun DrawScope.drawGenerated(palette: GeneratedPalette) {
  val w = size.width
  val band = size.height * BandFraction
  val field = size.height - band
  drawRect(palette.field)
  clipRect(top = band) {
    val big = w * 1.1f
    drawCircle(
      palette.near,
      radius = big / 2,
      center =
        Offset(
          w * (palette.a - 60) / 100f + big / 2,
          band + field * (palette.b - 70) / 100f + big / 2,
        ),
    )
    val small = w * 0.8f
    drawCircle(
      palette.far,
      radius = small / 2,
      center =
        Offset(
          w * (40 + palette.a % 50) / 100f + small / 2,
          band + field * (20 + palette.b % 40) / 100f + small / 2,
        ),
    )
  }
  drawRect(palette.band, size = Size(w, band))
}

/** Text on a made cover. */
@Composable
private fun CoverText(text: String, size: TextUnit, weight: Int, color: Color, maxLines: Int) {
  BasicText(
    text,
    style =
      Design.type[TextRole.Body].copy(
        fontWeight = FontWeight(weight),
        color = color,
        fontSize = size,
        lineHeight = 1.02.em,
        letterSpacing = (-0.01).em,
      ),
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
  )
}

private const val BandFraction = 0.13f

/** The colors of a made cover, from its title's [seed] and its platform's [tone]. */
private class GeneratedPalette(seed: UInt, tone: Color) {
  private val hue = (seed % 360u).toFloat()
  val a = ((seed shr 3) % 100u).toInt()
  val b = ((seed shr 9) % 100u).toInt()
  val field = lerp(oklch(0.42f, 0.06f, hue), tone, 0.45f)
  val band = lerp(tone, Color.Black, 0.35f)
  val near = oklch(0.55f, 0.07f, (hue + 40) % 360, 0.55f)
  val far = oklch(0.30f, 0.05f, (hue + 200) % 360, 0.6f)
  val text = Color(0xFFF3EEE6)
  val bandText = Color.White.copy(alpha = 0.82f)
}

/**
 * A made cover's title size as a share of its height: smaller for long titles and narrow boxes, and
 * small enough that its longest word fits across, so no word breaks.
 */
private fun titleSize(title: String, aspect: Float): Float {
  val size =
    (0.55f / sqrt(title.length + 4f)).coerceIn(0.085f, 0.16f) *
      minOf(1f, aspect / 0.71f * 0.9f + 0.1f)
  val longest = title.split(' ').maxOf { it.length }.coerceAtLeast(1)
  // A bold glyph is about 0.6 of the size wide; the title has 84% of the width.
  return minOf(size, aspect * 0.84f / (longest * 0.6f))
}

/**
 * A hash of [title] that's the same on every run and platform: 32-bit FNV-1a over its code points.
 * Made covers take their colors and shapes from it.
 */
internal fun titleHash(title: String): UInt {
  var hash = 2166136261u
  var i = 0
  while (i < title.length) {
    val c = title[i]
    val next = title.getOrNull(i + 1)
    val codePoint =
      if (c.isHighSurrogate() && next != null && next.isLowSurrogate()) {
        i++
        ((c.code - 0xD800) shl 10) + (next.code - 0xDC00) + 0x10000
      } else {
        c.code
      }
    hash = (hash xor codePoint.toUInt()) * 16777619u
    i++
  }
  return hash
}

/**
 * How far a mark in a cover's bottom end corner reaches in from both edges, with a gap, or null for
 * a mark that isn't in the corner.
 */
private val CoverMark.cornerSize: Dp?
  get() =
    when (this) {
      CoverMark.OnDevice,
      CoverMark.Queued -> DotInset + DotSize + MarkEdge + MarkGap
      CoverMark.Failed -> FailedInset + FailedSize + MarkEdge + MarkGap
      is CoverMark.Downloading,
      CoverMark.NotOnServer -> null
    }

private val DotInset = 6.dp
private val DotSize = 10.dp
private val FailedInset = 4.dp
private val FailedSize = 18.dp

/** How far a mark's dark edge reaches past it. */
private val MarkEdge = 2.dp

/** The room between a corner mark and a made cover's title, so the two read apart. */
private val MarkGap = Space.s

/** The mark of a game's state, over its cover. */
@Composable
private fun BoxScope.CoverMarkView(mark: CoverMark) {
  val colors = Design.colors
  val edge = Color.Black.copy(alpha = 0.45f)
  when (mark) {
    CoverMark.OnDevice ->
      Box(
        Modifier.align(Alignment.BottomEnd).padding(DotInset).size(DotSize).drawBehind {
          drawCircle(edge, radius = size.minDimension / 2 + MarkEdge.toPx())
          drawCircle(colors.onArt)
        },
      )
    CoverMark.Queued ->
      Box(
        Modifier.align(Alignment.BottomEnd).padding(DotInset).size(DotSize).drawBehind {
          val r = size.minDimension / 2
          drawCircle(edge, radius = r + MarkEdge.toPx(), style = Stroke(2.dp.toPx()))
          drawCircle(colors.onArt, radius = r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        },
      )
    CoverMark.Failed ->
      Box(
        Modifier.align(Alignment.BottomEnd).padding(FailedInset).size(FailedSize).drawBehind {
          drawCircle(edge, radius = size.minDimension / 2 + MarkEdge.toPx())
          drawCircle(colors.fail)
        },
        contentAlignment = Alignment.Center,
      ) {
        StyledText("!", Design.type.glyph, color = Color.White)
      }
    is CoverMark.Downloading ->
      ArtStrip {
        Column(
          verticalArrangement = Arrangement.spacedBy(3.dp),
          horizontalAlignment = Alignment.End,
        ) {
          mark.progress?.let {
            StyledText("${(it * 100).toInt()}%", Design.type.glyph, color = colors.onArt)
          }
          Box(
            Modifier.fillMaxWidth()
              .height(3.dp)
              .background(Color.White.copy(alpha = 0.3f), Shapes.pill),
          ) {
            Box(
              Modifier.fillMaxWidth(mark.progress ?: 0f)
                .height(3.dp)
                .background(colors.onArt, Shapes.pill),
            )
          }
        }
      }
    // Along the top, where a made cover's band is, since its title is at the bottom.
    CoverMark.NotOnServer ->
      ArtStrip(top = true) {
        StyledText(NotOnServer, Design.type.glyph, color = colors.onArt, maxLines = 2)
      }
  }
}

/** A strip along a cover's bottom or [top], darkened so what's on it reads over any art. */
@Composable
private fun BoxScope.ArtStrip(top: Boolean = false, content: @Composable () -> Unit) {
  val shade = listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))
  Box(
    Modifier.align(if (top) Alignment.TopStart else Alignment.BottomStart)
      .fillMaxWidth()
      .background(Brush.verticalGradient(if (top) shade.reversed() else shade))
      .padding(
        start = 6.dp,
        end = 6.dp,
        top = if (top) 6.dp else 10.dp,
        bottom = if (top) 10.dp else 6.dp,
      ),
  ) {
    content()
  }
}

/** What a local game's cover says. */
const val NotOnServer = "Not on your server"

/**
 * A cover that takes focus, standing on a [Shelf] or a [ShelfGrid]'s shelf. Focus lifts it off the
 * shelf, with its label under the shelf's front: the [CoverArt.title], and its [facts] line under
 * it. The label overflows the tile's width, over its neighbors' empty label space, but stays on the
 * screen. The tile is as wide as its cover, or centers it in a wider slot.
 *
 * @param height the cover's height; the tile adds the shelf's front and the room for the label.
 * @param aspect the cover's shape, when it was laid out at one, as a [CoverGrid] does.
 * @param description what accessibility services say for it, the title by default.
 * @param coverModifier applies to the cover inside the tile, such as a test tag for its state.
 */
@Composable
fun CoverTile(
  key: String,
  art: CoverArt,
  height: Dp,
  modifier: Modifier = Modifier,
  facts: String? = null,
  mark: CoverMark? = null,
  description: String? = null,
  stateDescription: String? = null,
  onConfirm: (() -> Unit)? = null,
  onAction: (Action) -> Boolean = { false },
  coverModifier: Modifier = Modifier,
  aspect: Float? = null,
) {
  val interactions = remember { MutableInteractionSource() }
  val focused by interactions.collectIsFocusedAsState()
  val pressed by interactions.collectIsPressedAsState()
  FlightSource(Flight(key, art.title), focused)
  Layout(
    content = {
      Cover(
        art,
        height,
        coverModifier
          .flight(key, Durations.Close)
          .launchLift(subject = focused)
          .lift(focused, Lift.Object, Shapes.cover, pressed),
        mark,
        aspect = aspect,
      )
      SwappingLabel(focused) { CoverLabel(art.title, facts) }
    },
    modifier =
      modifier.focusItem(
        key,
        lift = Lift.None,
        interactionSource = interactions,
        onConfirm = onConfirm,
        description = description ?: art.title,
        stateDescription = stateDescription,
        onAction = onAction,
      ),
    measurePolicy = standingPolicy(height, LabelWidth, kept = true),
  )
}

/**
 * Lays out an item standing on a shelf: the first child, standing [height] high at the bottom of
 * that room and centered across, and a label, the second child if any, under the shelf's front, as
 * wide as the item or [labelWidth] if that's wider. A label [kept] on the screen shifts back onto
 * it.
 */
@Composable
internal fun standingPolicy(height: Dp, labelWidth: Dp, kept: Boolean): MeasurePolicy {
  val stage = LocalStage.current
  val metrics = Design.metrics
  val ledge = LocalShelfLedge.current
  return MeasurePolicy { measurables, constraints ->
    val area = height.roundToPx()
    val standing =
      measurables[0].measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = area))
    val width = max(standing.width, constraints.minWidth)
    val label =
      measurables.getOrNull(1)?.measure(Constraints(maxWidth = max(labelWidth.roundToPx(), width)))
    layout(width, area + ledge.front.roundToPx() + ledge.room.roundToPx()) {
      val x = (width - standing.width) / 2
      standing.place(x, area - standing.height)
      if (label != null) {
        // Shift a label that would run off the screen's end back onto it.
        var labelX = x
        val root = stage?.root
        val here = coordinates
        if (kept && root != null && here != null && root.isAttached && here.isAttached) {
          val left = root.localPositionOf(here, Offset.Zero).x + labelX
          val over = left + label.width - (root.size.width - metrics.pageMargin.toPx())
          if (over > 0) labelX -= over.roundToInt()
        }
        label.place(labelX, area + (ledge.front + LabelGap).roundToPx())
      }
    }
  }
}

/**
 * A label that shows while [shown], as under the focused cover: it rises a little into place as it
 * arrives, after the last one has begun to go, and fades as it goes.
 */
@Composable
private fun SwappingLabel(shown: Boolean, content: @Composable () -> Unit) {
  val motion = Design.motion
  val reveal = remember { Animatable(if (shown) 1f else 0f) }
  LaunchedEffect(shown, motion) {
    if (shown) {
      reveal.animateTo(1f, motion.arrive(Durations.LabelIn, Durations.LabelDelay))
    } else {
      reveal.animateTo(0f, motion.leave(Durations.LabelOut))
    }
  }
  val showing by remember { derivedStateOf { reveal.value > 0f } }
  if (!shown && !showing) return
  val rise = if (shown && !motion.reduced) LabelRise else 0.dp
  Box(
    Modifier.graphicsLayer {
      alpha = reveal.value
      translationY = rise.toPx() * (1f - reveal.value)
    },
  ) {
    content()
  }
}

/** How far a label rises into place. */
private val LabelRise = 4.dp

/** The focused cover's label: its title, and its facts under it. */
@Composable
internal fun CoverLabel(title: String, facts: String?) {
  Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
    Text(title, role = TextRole.Item, maxLines = 1)
    if (!facts.isNullOrEmpty()) Text(facts, role = TextRole.Body, quiet = true, maxLines = 1)
  }
}

private val LabelWidth = 240.dp

/**
 * The image loader for covers. It keeps the covers it fetched in [cacheDir], so they show offline
 * and after a restart. The server's covers need no sign-in, so requests carry no token, which also
 * keeps it from reaching the metadata sources' image hosts.
 */
fun coverImageLoader(context: PlatformContext, cacheDir: File): ImageLoader =
  ImageLoader.Builder(context)
    .diskCache {
      DiskCache.Builder().directory(cacheDir.path.toPath()).maxSizeBytes(CACHE_SIZE).build()
    }
    .build()

/** Enough for the covers of a large library at the sizes the server keeps. */
private const val CACHE_SIZE = 512L * 1024 * 1024
