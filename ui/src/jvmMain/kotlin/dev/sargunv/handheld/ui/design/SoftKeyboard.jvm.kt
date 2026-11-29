package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/** The desktop has a keyboard of its own, so this only passes the requests on to Compose. */
@Composable
internal actual fun rememberSoftKeyboard(): SoftKeyboard {
  val controller = LocalSoftwareKeyboardController.current
  return remember(controller) {
    object : SoftKeyboard {
      override fun show() {
        controller?.show()
      }

      override fun hide() {
        controller?.hide()
      }
    }
  }
}
