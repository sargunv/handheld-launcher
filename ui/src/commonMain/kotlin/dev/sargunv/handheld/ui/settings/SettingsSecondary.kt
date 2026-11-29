package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.romm.RommAccount
import dev.sargunv.handheld.data.settings.AButtonPosition
import dev.sargunv.handheld.data.settings.ConfirmButton
import dev.sargunv.handheld.data.settings.InputSettings
import dev.sargunv.handheld.ui.about.APP_LICENCE
import dev.sargunv.handheld.ui.about.AppName
import dev.sargunv.handheld.ui.design.FaceButtons
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.ProgressBar
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.input.FacePosition
import dev.sargunv.handheld.ui.input.PadButton
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.gameCount
import dev.sargunv.handheld.ui.places.label
import dev.sargunv.handheld.ui.places.signedIn

/** The lower screen on Settings: a picture of the focused section's state. */
@Composable
internal fun SettingsSecondary(state: AppState) {
  val view = state.settingsView
  val signedIn = state.data.romm.state.collectAsState().value.signedIn == true
  val section = view.shown(settingsSections(signedIn, state.retroAchievements != null))
  val settings by state.data.settings.settings.collectAsState()
  Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
    Text(
      section.title,
      Modifier.testTag("settings:lower:title").semantics { heading() },
      role = TextRole.LowerTitle,
    )
    when (section) {
      SettingsSection.Controls -> ControlsPicture(settings.input)
      SettingsSection.RomM -> RommPicture(state)
      SettingsSection.RetroAchievements -> RetroAchievementsPicture(state)
      SettingsSection.Emulators -> {
        val platforms = view.platforms
        val apps = view.apps
        if (platforms != null && apps != null) {
          val close =
            Fact("Close emulators", if (settings.closeEmulators) "On" else "Off").takeIf {
              state.platform.launcher.canCloseEmulators
            }
          FactList(
            listOfNotNull(close) + platforms.map { Fact(it.name, platformApp(it, settings, apps)) },
          )
        }
      }
      SettingsSection.Storage -> {
        val storage = settings.storage
        val byId = view.spaces.associateBy { it.target.id }
        val arranged = storage.arrange(view.spaces.map { it.target })
        val next = arranged.firstOrNull(storage::isOn)
        FactList(listOfNotNull(next?.let { Fact("New games", it.label) }))
        for (target in arranged) {
          val space = byId.getValue(target.id)
          val on = if (storage.isOn(target)) "On" else "Off"
          Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(target.label, role = TextRole.ItemTitle)
            Text("${space.free} · $on", role = TextRole.Facts)
            space.fill?.let { ProgressBar(it) }
          }
        }
      }
      SettingsSection.About ->
        FactList(
          listOf(
            Fact(AppName, state.platform.appInfo.version),
            Fact("Licence", APP_LICENCE),
          ),
        )
    }
  }
}

/** The face buttons where they sit, with the ones that confirm and go back named. */
@Composable
private fun ControlsPicture(input: InputSettings) {
  val (confirm, back) =
    when (input.confirmButton) {
      ConfirmButton.A -> PadButton.A to PadButton.B
      ConfirmButton.B -> PadButton.B to PadButton.A
    }
  val positions =
    when (input.aButtonPosition) {
      AButtonPosition.South ->
        mapOf(
          FacePosition.North to PadButton.Y,
          FacePosition.East to PadButton.B,
          FacePosition.South to PadButton.A,
          FacePosition.West to PadButton.X,
        )
      AButtonPosition.East ->
        mapOf(
          FacePosition.North to PadButton.X,
          FacePosition.East to PadButton.A,
          FacePosition.South to PadButton.B,
          FacePosition.West to PadButton.Y,
        )
    }
  Column(
    Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.xl),
  ) {
    FaceButtons(positions, confirm, back, Modifier.padding(top = Space.m))
    FactList(
      listOf(
        Fact("Confirm button", input.confirmButton.label),
        Fact("A button position", input.aButtonPosition.label),
      ),
    )
  }
}

/** The server and account signed in to, how the last sync went, and the library's size. */
@Composable
private fun RommPicture(state: AppState) {
  val account = state.data.romm.state.collectAsState().value as? RommAccount ?: return
  val sync by state.data.romm.sync.collectAsState()
  val uploads by state.data.romm.uploadAccess.collectAsState()
  val platforms = state.settingsView.platforms
  val credentials = account.credentials
  FactList(
    listOfNotNull(
      Fact("Server", credentials.baseUrl),
      Fact("Account", credentials.username),
      Fact("Last sync", sync.label, tag = "settings:lower:sync"),
      platforms?.let { list ->
        val games = gameCount(list.sumOf { it.romCount })
        val count = if (list.size == 1) "1 platform" else "${list.size} platforms"
        Fact("Library", "$games · $count", tag = "settings:lower:library")
      },
      uploads?.let { Fact("Uploads", it.label) },
    ),
  )
}

/**
 * The account signed in to, its points and hardcore mode, or how the sign-in went. Points show once
 * RetroAchievements has answered, so not offline.
 */
@Composable
private fun RetroAchievementsPicture(state: AppState) {
  val signIn = state.platform.retroAchievements ?: return
  val account by signIn.account.collectAsState()
  val attempt by signIn.attempt.collectAsState()
  val hardcore = state.data.settings.settings.collectAsState().value.achievements.hardcore
  val points by signIn.points.collectAsState()
  val signedIn = account
  if (signedIn == null) {
    FactList(
      listOfNotNull(
        Fact("Account", "Not signed in"),
        state.retroAchievements?.status(attempt)?.let { Fact("Sign-in", it) },
      ),
    )
  } else {
    FactList(
      listOfNotNull(
        Fact("Account", signedIn.username),
        points?.let { Fact("Points", "${it.hardcore} hardcore · ${it.softcore} softcore") },
        Fact("Hardcore mode", if (hardcore) "On" else "Off"),
      ),
    )
  }
}
