package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * The colors of one theme. The interface around the covers stays quiet: warm neutrals, with the
 * platforms' tones as faint light, so box art is the only strong color.
 */
@Immutable
class DesignColors
internal constructor(
  val isDark: Boolean,
  /** The screen itself. */
  val ground: Color,
  /** Tiles, panels and secondary buttons, a step toward the viewer. */
  val raised: Color,
  /** Text, and the primary button's fill. */
  val ink: Color,
  /** Secondary text: facts, values, hints. */
  val quiet: Color,
  /** Rules, tracks and placeholders. */
  val line: Color,
  /** What failed. */
  val fail: Color,
  /** Marks and text drawn over art, which is dark or light whatever the theme. */
  val onArt: Color,
  /** The plates fixed along a page's edges, which its content passes under: solid, no grille. */
  val plate: Color,
  /** A shelf's front, which covers and tiles stand on. */
  val shelf: Color,
  /** The lit edge of a plate or a shelf, on the side toward the light. */
  val edge: Color,
  /** The shadow a plate or a shelf casts on the ground, and on content passing under a plate. */
  val cast: Color,
  internal val lift: LiftShadow,
  internal val atmosphere: Atmosphere,
) {
  /** The ground, tinted toward a platform's [tone], for its pages. */
  fun toned(tone: Color): Color = lerp(ground, tone, atmosphere.toneTint)

  /** A plate or a shelf's [surface] on a platform's pages, tinted toward its [tone]. */
  internal fun furniture(surface: Color, tone: Color, tint: Float): Color =
    lerp(surface, tone, FurnitureTint * tint)

  /** A platform tile's fill: the raised surface mixed with its [tone]. */
  fun tile(tone: Color): Color = lerp(raised, tone, 0.38f)

  /**
   * A control's fill on a raised panel, such as a dialog's button or a menu's focused row: a step
   * away from the panel.
   */
  val raisedOnPanel: Color
    get() = if (isDark) lerp(raised, ink, 0.09f) else ground

  /** Text on the ink fill of a primary button. */
  val onInk: Color
    get() = ground

  companion object {
    val Dark =
      DesignColors(
        isDark = true,
        ground = Color(0xFF1D1B19),
        raised = Color(0xFF292724),
        ink = Color(0xFFEBE6DE),
        quiet = Color(0xFF9A938A),
        line = Color(0xFF3A3733),
        fail = Color(0xFFC4503F),
        onArt = Color(0xFFF4F0EA),
        plate = Color(0xFF292724),
        shelf = Color(0xFF2B2926),
        edge = Color(0xFFEBE6DE).copy(alpha = 0.10f),
        cast = Color.Black.copy(alpha = 0.5f),
        lift =
          LiftShadow(
            far = ShadowLayer(30, -14, 22, Color.Black.copy(alpha = 0.75f)),
            near = ShadowLayer(6, 0, 2, Color.Black.copy(alpha = 0.4f)),
          ),
        atmosphere =
          Atmosphere(
            toneTint = 0.09f,
            grille = Color(0xFFFFF4E4).copy(alpha = 0.08f),
            vignette = 0.35f,
            scrim = Color.Black.copy(alpha = 0.55f),
          ),
      )

    val Light =
      DesignColors(
        isDark = false,
        ground = Color(0xFFE3E0DA),
        raised = Color(0xFFF2F0EC),
        ink = Color(0xFF22201D),
        quiet = Color(0xFF6D675F),
        line = Color(0xFFCDC8C0),
        fail = Color(0xFFB4402F),
        onArt = Color(0xFFF4F0EA),
        plate = Color(0xFFF2F0EC),
        // Softer than the plates, so a shelf doesn't read as a table's row.
        shelf = Color(0xFFECEAE5),
        edge = Color.White.copy(alpha = 0.95f),
        cast = Color(0xFF34281C).copy(alpha = 0.16f),
        lift =
          LiftShadow(
            far = ShadowLayer(26, -14, 20, Color(0xFF34281C).copy(alpha = 0.45f)),
            near = ShadowLayer(5, 0, 2, Color(0xFF34281C).copy(alpha = 0.18f)),
          ),
        atmosphere =
          Atmosphere(
            toneTint = 0.11f,
            grille = Color(0xFF281E14).copy(alpha = 0.09f),
            vignette = 0.10f,
            scrim = Color(0xFF2A241E).copy(alpha = 0.35f),
          ),
      )
  }
}

/** How far a platform's pages tint the plates and shelves toward its tone. */
private const val FurnitureTint = 0.07f

/** One layer of a box shadow, as CSS writes it: blur, spread and vertical offset, in dp. */
@Immutable
internal data class ShadowLayer(val blur: Int, val spread: Int, val y: Int, val color: Color) {
  val offset: DpOffset
    get() = DpOffset(0.dp, y.dp)

  /** How far past the item's bottom edge this layer shows. */
  val reach: Dp
    get() = (y + spread + blur).dp
}

/** The shadow under a lifted item: a soft far one and a tight near one. */
@Immutable
internal data class LiftShadow(val far: ShadowLayer, val near: ShadowLayer) {
  /** How far past the item the shadow shows, which a container's edge mustn't cut off. */
  val reach: Dp
    get() = maxOf(far.reach, near.reach)
}

/** How strongly the backdrop's tint and textures show in a theme. */
@Immutable
internal data class Atmosphere(
  /** How far a platform's pages tint the ground toward its tone. */
  val toneTint: Float,
  /** The grille's dots. */
  val grille: Color,
  /** The black at the vignette's edge. */
  val vignette: Float,
  /** What covers the screen behind a dialog. */
  val scrim: Color,
)

/** An sRGB color from OKLCH, as CSS's `oklch()` gives it: [lightness] 0–1, [hue] in degrees. */
internal fun oklch(lightness: Float, chroma: Float, hue: Float, alpha: Float = 1f): Color {
  val radians = hue / 180f * kotlin.math.PI.toFloat()
  return Color(
      lightness,
      chroma * cos(radians),
      chroma * sin(radians),
      alpha,
      ColorSpaces.Oklab,
    )
    .convert(ColorSpaces.Srgb)
}
