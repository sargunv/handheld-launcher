package dev.sargunv.handheld.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.SideMenu
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.onAction
import dev.sargunv.handheld.ui.signin.SignInScreen

/**
 * The main menu, on Start from any launcher screen: a side menu over the screen that goes to the
 * top-level places. Back or Start closes it. Before sign-in it offers only Settings, which shows
 * over the sign-in.
 */
@Composable
internal fun MainMenu(state: AppState, onDismissRequest: () -> Unit) {
  val signedIn = state.data.romm.state.collectAsState().value.signedIn == true
  val places = if (signedIn) Place.entries else listOf(Place.Settings)
  // The place showing, when nothing covers it.
  val current =
    when {
      !signedIn -> Place.Settings.takeIf { state.signIn.navigator.current == SignInScreen.Settings }
      state.navigator.current == Screen.Places -> state.place
      else -> null
    }
  val queue by state.data.downloads.queue.collectAsState()
  SideMenu(
    onDismissRequest,
    title = "Menu",
    initialFocus = "main:${(current ?: places.first()).name}",
  ) {
    Column(
      Modifier.onAction { action ->
        if (action == Action.MainMenu) {
          onDismissRequest()
          true
        } else {
          false
        }
      },
      verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
      for (place in places) {
        val queued = if (place == Place.Downloads) queue.size else 0
        ListRow(
          "main:${place.name}",
          place.title,
          value = if (queued > 0) "$queued" else null,
          selected = place == current,
          description = if (queued > 0) "${place.title}, $queued in the queue" else null,
          onConfirm = {
            onDismissRequest()
            if (signedIn) state.goTo(place) else state.signIn.showSettings()
          },
        )
      }
    }
  }
}
