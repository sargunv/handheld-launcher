package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.Composable

/** The system's on-screen keyboard, which a [TextField] shows while it's being edited. */
internal interface SoftKeyboard {
  /** Asks for the keyboard, for the text field that has focus. */
  fun show()

  /** Puts the keyboard away. */
  fun hide()
}

/** The on-screen keyboard of the window this composes in. */
@Composable internal expect fun rememberSoftKeyboard(): SoftKeyboard
