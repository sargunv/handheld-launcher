package dev.sargunv.handheld.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import dev.sargunv.handheld.ui.design.Design

/**
 * The colors the screens drew with before the design system, now its tokens. Screens move to the
 * design's components and drop this as they do.
 */
internal object Palette {
  val background: Color
    @Composable @ReadOnlyComposable get() = Design.colors.ground

  val secondaryBackground: Color
    @Composable @ReadOnlyComposable get() = Design.colors.ground

  val tile: Color
    @Composable @ReadOnlyComposable get() = Design.colors.raised

  val dialog: Color
    @Composable @ReadOnlyComposable get() = Design.colors.raised

  val text: Color
    @Composable @ReadOnlyComposable get() = Design.colors.ink

  val mutedText: Color
    @Composable @ReadOnlyComposable get() = Design.colors.quiet
}
