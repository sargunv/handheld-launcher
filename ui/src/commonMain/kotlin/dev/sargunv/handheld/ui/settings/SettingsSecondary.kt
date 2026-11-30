package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.romm.RommAccount
import dev.sargunv.handheld.ui.about.APP_LICENCE
import dev.sargunv.handheld.ui.about.AppName
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.ProgressBar
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.gameCount
import dev.sargunv.handheld.ui.places.label
import dev.sargunv.handheld.ui.places.rememberNow
import dev.sargunv.handheld.ui.places.shownStatus
import dev.sargunv.handheld.ui.places.signedIn

/** The lower screen on Settings: a picture of the focused section's state. */
@Composable
internal fun SettingsSecondary(state: AppState) {
  val view = state.settingsView
  val signedIn = state.data.romm.state.collectAsState().value.signedIn == true
  val section = view.shown(settingsSections(signedIn))
  val settings by state.data.settings.settings.collectAsState()
  Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
    Text(
      section.title,
      Modifier.testTag("settings:lower:title").semantics { heading() },
      role = TextRole.Display,
    )
    when (section) {
      SettingsSection.RomM -> RommPicture(state)
      SettingsSection.OpenWith -> {
        val platforms = view.platforms
        val apps = view.apps
        if (platforms != null && apps != null) {
          FactList(platforms.map { Fact(it.name, platformApp(it, settings, apps)) })
        }
      }
      SettingsSection.BuiltInPlayer -> BuiltInPlayerPicture(state)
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
            Text(target.label, role = TextRole.Item)
            Text("${space.free}\n$on", role = TextRole.Body, quiet = true)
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

/** The server and account signed in to, how the last sync went, and the library's size. */
@Composable
private fun RommPicture(state: AppState) {
  val account = state.data.romm.state.collectAsState().value as? RommAccount ?: return
  val sync by state.data.romm.sync.collectAsState()
  val lastSynced by state.data.romm.lastSynced.collectAsState()
  val now = rememberNow(state.data.clock, lastSynced)
  val uploads by state.data.romm.uploadAccess.collectAsState()
  val platforms = state.settingsView.platforms
  val credentials = account.credentials
  FactList(
    listOfNotNull(
      Fact("Server", credentials.baseUrl),
      Fact("Account", credentials.username),
      Fact(
        "Last sync",
        shownStatus(sync, lastSynced, now) ?: sync.label,
        tag = "settings:lower:sync",
      ),
      platforms?.let { list ->
        val games = gameCount(list.sumOf { it.romCount })
        val count = if (list.size == 1) "1 platform" else "${list.size} platforms"
        Fact("Library", "$games, $count", tag = "settings:lower:library")
      },
      uploads?.let { Fact("Uploads", it.label) },
    ),
  )
}

/**
 * Where the A button sits, and on platforms that offer achievements, the RetroAchievements account
 * and its points. Points show once RetroAchievements has answered, so not offline.
 */
@Composable
private fun BuiltInPlayerPicture(state: AppState) {
  val settings by state.data.settings.settings.collectAsState()
  val aButton = Fact("A button position", settings.input.aButtonPosition.label)
  val signIn = state.platform.retroAchievements
  val account = signIn?.account?.collectAsState()?.value
  val points = signIn?.points?.collectAsState()?.value?.takeIf { account != null }
  FactList(
    listOfNotNull(
      aButton,
      signIn?.let { Fact("RetroAchievements", account?.username ?: "Not signed in") },
      points?.let { Fact("Points", "${it.hardcore} hardcore, ${it.softcore} softcore") },
    ),
  )
}
