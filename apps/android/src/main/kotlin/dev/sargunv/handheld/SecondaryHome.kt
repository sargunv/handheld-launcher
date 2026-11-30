package dev.sargunv.handheld

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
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
 *
 * Android starts it only when the display first needs a home. When the app is updated, it ends with
 * the old process, and the display goes back to a home that was there before, such as another
 * launcher's, so the launcher puts it back with [restore].
 */
class SecondaryHomeActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.addFlags(
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
    )
    setContent { EmptySecondaryScreen() }
    made++
  }

  override fun onDestroy() {
    made--
    super.onDestroy()
  }

  private var topResumed = false

  override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
    super.onTopResumedActivityChanged(isTopResumedActivity)
    // This window can't take the controller, so it goes back to the first display. After the
    // changes already on their way, which may have moved the first display back in front.
    topResumed = isTopResumedActivity
    if (isTopResumedActivity) window.decorView.post { if (topResumed) giveFocusToFirstDisplay() }
  }

  companion object {
    /** How many of these this process has made and not yet destroyed. */
    private var made = 0

    /**
     * Puts this back as the second display's home, when the app is the home app and this process
     * has none there, as after an update. One already there, from before the process started, comes
     * to the front instead of another starting.
     */
    fun restore(activity: Activity) {
      if (made > 0 || !activity.isDefaultHome()) return
      val display = activity.secondaryDisplay() ?: return
      activity.startActivity(
        // Its own task affinity finds the task of one already there.
        Intent(activity, SecondaryHomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId).toBundle(),
      )
    }
  }
}
