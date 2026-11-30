package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fitInside
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.composeunstyled.LocalContentColor
import com.composeunstyled.LocalTextStyle

/** The design's values for the screen being drawn. */
@Immutable
internal class DesignValues(
  val colors: DesignColors,
  val type: DesignType,
  val metrics: DesignMetrics,
)

// Outside a DesignScreen, as in a test that shows one component, the reference screen in dark.
internal val LocalDesign = staticCompositionLocalOf {
  DesignValues(
    DesignColors.Dark,
    DesignType(FontFamily.Default),
    DesignMetrics(960.dp, ReferenceHeight),
  )
}

/**
 * Whether what's drawn sits on a raised panel, such as a dialog, so controls take a fill that
 * stands out from it.
 */
internal val LocalOnPanel = staticCompositionLocalOf { false }

/** The design system: the tokens the components draw with, for the screen being drawn. */
object Design {
  /** The colors, light or dark as the system is. */
  val colors: DesignColors
    @Composable @ReadOnlyComposable get() = LocalDesign.current.colors

  /** The type styles, one per [TextRole]. */
  val type: DesignType
    @Composable @ReadOnlyComposable get() = LocalDesign.current.type

  /** The sizes that follow from the screen's size. */
  val metrics: DesignMetrics
    @Composable @ReadOnlyComposable get() = LocalDesign.current.metrics

  /** The spacing scale. */
  val space: Space
    get() = Space

  /** The shapes. */
  val shapes: Shapes
    get() = Shapes
}

/**
 * One screen of the app, such as the upper or the lower one: everything drawn inside takes the
 * design's colors, type and sizes from here. It follows the system's light or dark theme.
 *
 * Inside, the design draws at the reference screen's size: it scales the density by [designScale],
 * so a dp means the same share of every screen, and [Design.metrics] adapts what doesn't scale,
 * such as cover heights on a short screen.
 *
 * Its ground runs under the system's bars, while its content stays clear of them, of a display's
 * cutout, and of the on-screen keyboard while it shows, where they cover the screen.
 *
 * A [Dialog] opened anywhere inside shows over all of it.
 *
 * @param backdrop draws the ground behind the content, with its tint, vignette and grille. Without
 *   it, as for a menu over a game, the screen is clear.
 * @param dark the theme, the system's by default.
 * @param scale overrides [designScale], as for a catalog page taller than a screen.
 */
@Composable
fun DesignScreen(
  modifier: Modifier = Modifier,
  backdrop: Boolean = true,
  dark: Boolean = isSystemInDarkTheme(),
  scale: Float? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  BoxWithConstraints(modifier.fillMaxSize()) {
    val factor = scale ?: designScale(maxWidth, maxHeight)
    val outer = LocalDensity.current
    val density = remember(outer, factor) { Density(outer.density * factor, outer.fontScale) }
    val colors = if (dark) DesignColors.Dark else DesignColors.Light
    val type = rememberDesignType()
    val metrics = DesignMetrics(maxWidth / factor, maxHeight / factor)
    val values =
      remember(colors, type, metrics.width, metrics.height) {
        DesignValues(colors, type, metrics)
      }
    val stage = remember { Stage() }
    val dialogs = remember { DialogLayer() }
    val motion = if (systemReducesMotion()) Motion.Reduced else Motion.Full
    CompositionLocalProvider(
      LocalDensity provides density,
      LocalDesign provides values,
      LocalMotion provides motion,
      LocalStage provides stage,
      LocalDialogLayer provides dialogs,
      // Text that doesn't pick a role still takes the typeface.
      LocalTextStyle provides type.default,
      LocalContentColor provides colors.ink,
    ) {
      Box(Modifier.fillMaxSize().onPlaced { stage.root = it }) {
        if (backdrop) Backdrop(stage, colors, Modifier.matchParentSize())
        Box(Modifier.fillMaxSize().fitInside(WindowInsetsRulers.SafeDrawing.current)) { content() }
        LaunchShade(stage)
        dialogs.Dialogs()
      }
    }
  }
}
