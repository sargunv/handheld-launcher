package dev.sargunv.handheld.ui.design

import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Asks the input method manager directly. Compose shows the keyboard on API 30 and later through
 * the window's insets controller, which skips the request when it believes the keyboard was already
 * asked for, and a field focused from a controller rather than a touch gets no keyboard of
 * Android's own accord. The request is explicit, flags 0 rather than SHOW_IMPLICIT, since the input
 * method drops implicit ones while it counts a hardware keyboard as attached, as a gamepad may be.
 */
@Composable
internal actual fun rememberSoftKeyboard(): SoftKeyboard {
  val view = LocalView.current
  return remember(view) { InputMethodKeyboard(view) }
}

private class InputMethodKeyboard(private val view: View) : SoftKeyboard {
  private val manager: InputMethodManager?
    get() = view.context.getSystemService(InputMethodManager::class.java)

  override fun show() {
    manager?.showSoftInput(view, 0)
  }

  override fun hide() {
    manager?.hideSoftInputFromWindow(view.windowToken, 0)
  }
}
