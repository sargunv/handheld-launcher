package dev.sargunv.handheld.ui.design

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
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
 * The backdrop's two lights: the platform light from the top-left, in the tone of the platform the
 * screen shows, and the spotlight behind the focused item. Each eases to its new place or color
 * when focus or the platform changes, and is still otherwise.
 */
@Stable
class Lights internal constructor() {
  internal var root: LayoutCoordinates? = null

  // The screens that set a tone, newest last; the newest one shows. A screen leaving during a
  // transition then doesn't take the tone of the one arriving.
  private val tones = mutableStateListOf<Pair<Any, ScreenTone>>()

  /** The platform the screen shows, and whether it tints the ground. */
  internal val tone: ScreenTone
    get() = tones.lastOrNull()?.second ?: ScreenTone(null, false)

  internal fun claim(owner: Any, tone: ScreenTone) {
    val index = tones.indexOfFirst { it.first === owner }
    if (index < 0) tones.add(owner to tone)
    else if (tones[index].second != tone) tones[index] = owner to tone
  }

  internal fun release(owner: Any) {
    tones.removeAll { it.first === owner }
  }

  private var spotOwner: Any? = null

  /** The center of the focused item, or of the last one, in the screen's pixels. */
  internal var spotCenter: Offset by mutableStateOf(Offset.Unspecified)
    private set

  /** Whether an item has focus, so the spotlight shows. */
  internal var spotShown: Boolean by mutableStateOf(false)
    private set

  /** Puts the spotlight behind [item], which [owner] holds until it calls [spotOff]. */
  internal fun spotOn(owner: Any, item: LayoutCoordinates) {
    val root = root?.takeIf { it.isAttached } ?: return
    if (!item.isAttached) return
    spotOwner = owner
    spotCenter = root.localPositionOf(item, item.size.center.toOffset())
    spotShown = true
  }

  internal fun spotOff(owner: Any) {
    if (spotOwner !== owner) return
    spotOwner = null
    spotShown = false
  }

  /**
   * Where the focused item is, as a share of the screen, so a screen it opens can grow from it. The
   * middle when nothing has focus.
   */
  val focusOrigin: TransformOrigin
    get() {
      val size = root?.takeIf { it.isAttached }?.size ?: return TransformOrigin.Center
      if (!spotShown || !spotCenter.isSpecified || size.width == 0 || size.height == 0) {
        return TransformOrigin.Center
      }
      return TransformOrigin(spotCenter.x / size.width, spotCenter.y / size.height)
    }
}

/** The lights of the [DesignScreen] being drawn, or null outside one. */
val LocalLights = staticCompositionLocalOf<Lights?> { null }

/** A screen's platform, and whether its whole ground takes the platform's tone. */
@Immutable internal data class ScreenTone(val platform: PlatformSlug?, val tinted: Boolean)

/**
 * Lights the screen in [platform]'s tone while this is composed, or in a neutral light for null.
 * The newest screen to call it wins, so a screen can follow its focused item's platform too.
 *
 * @param tinted tints the whole ground too, for the pages of one platform, such as its games.
 */
@Composable
fun PlatformLight(platform: PlatformSlug?, tinted: Boolean = false) {
  val lights = LocalLights.current ?: return
  val owner = remember { Any() }
  SideEffect { lights.claim(owner, ScreenTone(platform, tinted && platform != null)) }
  DisposableEffect(lights, owner) { onDispose { lights.release(owner) } }
}

/**
 * The ground behind a screen: its color, tinted on a platform's pages, a vignette, the platform
 * light, the spotlight behind the focused item, and over it all a faint dot grille, like a
 * speaker's.
 */
@Composable
internal fun Backdrop(lights: Lights, colors: DesignColors, modifier: Modifier = Modifier) {
  val atmosphere = colors.atmosphere
  val tone = remember { Animatable(PlatformLook.Neutral.tone) }
  val tint = remember { Animatable(0f) }
  val spot = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
  val spotAlpha = remember { Animatable(0f) }

  // The platform the screen opens on shows at once; later ones ease in.
  LaunchedEffect(lights) {
    var first = true
    snapshotFlow { lights.tone }
      .collectLatest { (platform, tinted) ->
        val toned = if (tinted) 1f else 0f
        if (first) {
          first = false
          tone.snapTo(PlatformLook.of(platform).tone)
          tint.snapTo(toned)
          return@collectLatest
        }
        coroutineScope {
          launch { tone.animateTo(PlatformLook.of(platform).tone, tween(ToneMillis)) }
          launch { tint.animateTo(toned, tween(ToneMillis)) }
        }
      }
  }
  LaunchedEffect(lights) {
    var placed = false
    snapshotFlow { lights.spotCenter }
      .collectLatest { center ->
        if (!center.isSpecified) return@collectLatest
        if (!placed) {
          placed = true
          spot.snapTo(center)
        } else {
          // A spring, so following a scrolling item keeps its momentum.
          spot.animateTo(center, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow))
        }
      }
  }
  LaunchedEffect(lights) {
    snapshotFlow { lights.spotShown }
      .collectLatest { spotAlpha.animateTo(if (it) 1f else 0f, tween(SpotFadeMillis)) }
  }

  Box(
    modifier.drawWithCache {
      val grille = grilleBrush(this, atmosphere.grille)
      val spotRadius = Size(260.dp.toPx(), 220.dp.toPx())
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
        val light = lerp(colors.ground, tone.value, atmosphere.lightMix)
        ellipse(
          Offset(w * 0.12f, h * -0.1f),
          Size(w * 0.9f, h * 1.2f),
          0f to light,
          0.62f to light.copy(alpha = 0f),
        )
        if (spotAlpha.value > 0f) {
          val color = atmosphere.spot.copy(alpha = atmosphere.spot.alpha * spotAlpha.value)
          ellipse(spot.value, spotRadius, 0f to color, 0.7f to color.copy(alpha = 0f))
        }
        drawRect(grille)
      }
    },
  )
}

private const val ToneMillis = 600
private const val SpotFadeMillis = 220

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
