package dev.sargunv.handheld

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle
import android.view.Display

/**
 * Gives the controller back to what the first display shows. Android sends the controller to the
 * display it last moved to the front, which becomes the second display's when anything starts or
 * closes there, such as its home or the system's own panels on it. The app's windows there can't
 * take the controller, so without this it reaches no window at all, and Android stops the app as
 * not responding when a press waits too long.
 *
 * The launcher takes it back itself when it's what the first display shows; anything else there,
 * such as a game in another app, gets it back as [FocusReturnActivity] comes and goes over it.
 */
internal fun Activity.giveFocusToFirstDisplay() {
  val intent =
    if (handheldApp.launcherInFront.value) {
      launcherIntent().putExtra(EXTRA_TAKE_FOCUS, true)
    } else {
      Intent(this, FocusReturnActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
  startActivity(
    intent,
    ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
  )
}

/**
 * Shows nothing and finishes as it starts, on the first display, which puts the first display in
 * front again with what it showed, and so gives that the controller.
 */
class FocusReturnActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    finish()
  }
}
