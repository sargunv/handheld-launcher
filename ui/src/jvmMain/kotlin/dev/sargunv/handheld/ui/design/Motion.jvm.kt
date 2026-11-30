package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.Composable

/**
 * Whether to reduce motion on the desktop: full motion unless the `HANDHELD_REDUCE_MOTION`
 * environment variable or the `handheld.reduceMotion` property is `true`.
 */
@Composable internal actual fun systemReducesMotion(): Boolean = DesktopReducesMotion

private val DesktopReducesMotion =
  System.getProperty("handheld.reduceMotion")?.toBoolean()
    ?: System.getenv("HANDHELD_REDUCE_MOTION")?.toBoolean()
    ?: false
