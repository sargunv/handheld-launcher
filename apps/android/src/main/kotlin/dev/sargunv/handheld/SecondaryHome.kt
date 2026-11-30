package dev.sargunv.handheld

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.sargunv.handheld.ui.dualscreen.EmptySecondaryScreen

/**
 * The home screen of the second display while the app is the home app. Android starts one there for
 * the home app, and without one of ours it starts another launcher's, whose apps the controller or
 * a tap on the lower screen would reach.
 *
 * It shows nothing of its own. The launcher draws its lower screen over it in a presentation, and
 * the play companion shows over it during a game in another app. Its window takes neither focus nor
 * touch, so nothing on the lower screen takes the controller from the upper one.
 */
class SecondaryHomeActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.addFlags(
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
    )
    setContent { EmptySecondaryScreen() }
  }

  private var topResumed = false

  override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
    super.onTopResumedActivityChanged(isTopResumedActivity)
    // This window can't take the controller, so it goes back to the first display. After the
    // changes already on their way, which may have moved the first display back in front.
    topResumed = isTopResumedActivity
    if (isTopResumedActivity) window.decorView.post { if (topResumed) giveFocusToFirstDisplay() }
  }
}
