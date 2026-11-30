package dev.sargunv.handheld.ui.design

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import dev.sargunv.handheld.domain.platform.PlatformSlug
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * What a [DesignScreen] knows about the screen it draws: the platform whose pages it shows, which
 * tints the ground, and where the focused item is, so a screen it opens can grow from it.
 */
@Stable
class Stage internal constructor() {
  internal var root: LayoutCoordinates? = null

  /** The tone the screen is tinted toward, and how far, as the [Backdrop] eases between them. */
  internal val tone = Animatable(PlatformLook.Neutral.tone)
  internal val tint = Animatable(0f)

  // The screens that set a platform, newest last; the newest one shows. A screen leaving during a
  // transition then doesn't take the tone of the one arriving.
  private val platforms = mutableStateListOf<Pair<Any, PlatformSlug?>>()

  /** The platform whose pages the screen shows, or null. */
  internal val platform: PlatformSlug?
    get() = platforms.lastOrNull()?.second

  internal fun claim(owner: Any, platform: PlatformSlug?) {
    val index = platforms.indexOfFirst { it.first === owner }
    if (index < 0) platforms.add(owner to platform)
    else if (platforms[index].second != platform) platforms[index] = owner to platform
  }

  internal fun release(owner: Any) {
    platforms.removeAll { it.first === owner }
  }

  private var focusOwner: Any? = null

  /** A game starting on this screen: see [GameStart]. */
  internal val launch = LaunchState()

  /**
   * The focused item that a page opened now would fly from, such as a cover on a shelf, or null.
   * Not snapshot state: only a page opening reads it.
   */
  internal var focusFlight: Flight? = null

  // Not snapshot state: only a transition starting reads it, and nothing redraws when it moves.
  private var focusCenter: Offset = Offset.Unspecified

  /** Notes [item] as the focused one, which [owner] holds until it calls [unfocused]. */
  /** How many times focus has moved to another item. Reading this observes it. */
  internal var focusMoves by mutableIntStateOf(0)
    private set

  internal fun focused(owner: Any, item: LayoutCoordinates) {
    val root = root?.takeIf { it.isAttached } ?: return
    if (!item.isAttached) return
    if (focusOwner !== owner) focusMoves++
    focusOwner = owner
    focusCenter = root.localPositionOf(item, item.size.center.toOffset())
  }

  internal fun unfocused(owner: Any) {
    if (focusOwner !== owner) return
    focusOwner = null
    focusCenter = Offset.Unspecified
  }

  /** Where the middle of the focused item is on the screen, or null when nothing has focus. */
  internal val focusPoint: Offset?
    get() = focusCenter.takeIf { it.isSpecified && root?.isAttached == true }

  /**
   * Where the focused item is, as a share of the screen, so a screen it opens can grow from it. The
   * middle when nothing has focus.
   */
  val focusOrigin: TransformOrigin
    get() {
      val size = root?.takeIf { it.isAttached }?.size ?: return TransformOrigin.Center
      if (!focusCenter.isSpecified || size.width == 0 || size.height == 0) {
        return TransformOrigin.Center
      }
      return TransformOrigin(focusCenter.x / size.width, focusCenter.y / size.height)
    }
}

/** The stage of the [DesignScreen] being drawn, or null outside one. */
val LocalStage = staticCompositionLocalOf<Stage?> { null }

/**
 * Tints the screen's ground in [platform]'s tone while this is composed, for the pages of one
 * platform, such as its games. The newest screen to call it wins.
 */
@Composable
fun PlatformTone(platform: PlatformSlug?) {
  val stage = LocalStage.current ?: return
  val owner = remember { Any() }
  SideEffect { stage.claim(owner, platform) }
  DisposableEffect(stage, owner) { onDispose { stage.release(owner) } }
}

/**
 * The ground behind a screen: its color, tinted on a platform's pages, a vignette, and over it a
 * faint dot grille, like a speaker's. It redraws only while the tint changes.
 */
@Composable
internal fun Backdrop(stage: Stage, colors: DesignColors, modifier: Modifier = Modifier) {
  val atmosphere = colors.atmosphere
  val tone = stage.tone
  val tint = stage.tint

  // The platform the screen opens on shows at once; later ones ease in.
  LaunchedEffect(stage) {
    var first = true
    snapshotFlow { stage.platform }
      .collectLatest { platform ->
        val toned = if (platform != null) 1f else 0f
        if (first) {
          first = false
          if (platform != null) tone.snapTo(PlatformLook.of(platform).tone)
          tint.snapTo(toned)
          return@collectLatest
        }
        coroutineScope {
          // From neutral, the new tone fades in; between platforms, it eases across. Fading out
          // keeps the old tone.
          if (platform != null) {
            val next = PlatformLook.of(platform).tone
            if (tint.value == 0f) tone.snapTo(next)
            else launch { tone.animateTo(next, tween(ToneMillis)) }
          }
          tint.animateTo(toned, tween(ToneMillis))
        }
      }
  }

  Box(
    modifier.drawWithCache {
      val grille = grilleBrush(this, atmosphere.grille)
      onDrawBehind {
        val w = size.width
        val h = size.height
        drawRect(lerp(colors.ground, tone.value, tint.value * atmosphere.toneTint))
        ellipse(
          Offset(w * 0.5f, h * 0.4f),
          Size(w * 1.4f, h * 1.2f),
          0.55f to Color.Black.copy(alpha = 0f),
          1f to Color.Black.copy(alpha = atmosphere.vignette),
        )
        drawRect(grille)
      }
    },
  )
}

private const val ToneMillis = 600

/** Fills the screen with an elliptical radial gradient at [center] with the given [radii]. */
private fun DrawScope.ellipse(center: Offset, radii: Size, vararg stops: Pair<Float, Color>) {
  val squash = radii.height / radii.width
  translate(center.x, center.y) {
    scale(1f, squash, pivot = Offset.Zero) {
      drawRect(
        Brush.radialGradient(*stops, center = Offset.Zero, radius = radii.width),
        topLeft = Offset(-center.x, -center.y / squash),
        size = Size(size.width, size.height / squash),
      )
    }
  }
}

/** The grille: a dot every 14dp, drawn once into a tile that repeats. */
private fun grilleBrush(density: Density, color: Color): Brush {
  val pitch = with(density) { 14.dp.toPx() }.roundToInt().coerceAtLeast(4)
  val tile = ImageBitmap(pitch, pitch)
  CanvasDrawScope().draw(
    density,
    LayoutDirection.Ltr,
    Canvas(tile),
    Size(pitch.toFloat(), pitch.toFloat()),
  ) {
    drawCircle(
      color,
      radius = with(density) { 1.3.dp.toPx() },
      center = IntSize(pitch, pitch).center.toOffset(),
    )
  }
  return ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

/**
 * A plate's or a shelf's [surface] as it shows now: tinted toward the platform's tone on its pages,
 * as the ground is. Read it while drawing, so it follows the tone as it eases.
 */
internal fun Stage?.furniture(colors: DesignColors, surface: Color): Color =
  if (this == null) surface else colors.furniture(surface, tone.value, tint.value)
