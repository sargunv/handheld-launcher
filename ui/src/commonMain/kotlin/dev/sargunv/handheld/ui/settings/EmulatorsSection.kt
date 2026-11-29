package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.data.settings.AButtonPosition
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.ui.design.ConfirmDialog
import dev.sargunv.handheld.ui.design.RowTextInset
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.ToggleRow
import dev.sargunv.handheld.ui.game.InstalledApp
import dev.sargunv.handheld.ui.game.OpenWithScope
import dev.sargunv.handheld.ui.game.chainFor
import dev.sargunv.handheld.ui.game.opensIn
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Screen

/**
 * The Emulators section, with the library's [platforms] and installed [apps], each null while it's
 * read.
 */
internal fun LazyListScope.emulators(
  state: AppState,
  settings: Settings,
  platforms: List<Platform>?,
  apps: List<InstalledApp>?,
  open: (SettingsDialog) -> Unit,
) {
  // The built-in player's RetroPad is positional, so it maps the face buttons by where they sit.
  item(key = "aButton") {
    val position = settings.input.aButtonPosition
    val other =
      when (position) {
        AButtonPosition.South -> AButtonPosition.East
        AButtonPosition.East -> AButtonPosition.South
      }
    SettingRow(
      "settings:aButton",
      "A button position",
      position.label,
      consequence = "For built-in games",
      onConfirm = {
        state.data.settings.update { it.copy(input = it.input.copy(aButtonPosition = other)) }
      },
    )
  }
  // Only on devices with a root service the launcher can close emulators with.
  if (state.platform.launcher.canCloseEmulators) {
    item(key = "closeEmulators") {
      ToggleRow(
        "settings:closeEmulators",
        "Close emulators",
        settings.closeEmulators,
        onToggle = { on ->
          if (on) open(SettingsDialog.CloseEmulators)
          else state.data.settings.update { it.copy(closeEmulators = false) }
        },
        consequence = "Offered before a game starts",
      )
    }
  }
  item(key = "platforms") {
    Text(
      "Default app",
      Modifier.padding(horizontal = RowTextInset)
        .padding(top = Space.m, bottom = Space.xs)
        .semantics { heading() },
      role = TextRole.ShelfTitle,
    )
  }
  if (platforms == null || apps == null) return
  if (platforms.isEmpty()) {
    item(key = "noPlatforms") { SettingRow("settings:emulators:none", "No platforms", null) }
  }
  items(platforms, key = { it.slug.value }) { platform ->
    SettingRow(
      "settings:emulators:${platform.slug}",
      platform.name,
      platformApp(platform, settings, apps),
      onConfirm = {
        state.navigator.push(Screen.OpenWith(OpenWithScope.Platform(platform.slug), platform.name))
      },
    )
  }
}

/** The app [platform]'s games open in, unless a game or a collection chooses another. */
internal fun platformApp(platform: Platform, settings: Settings, apps: List<InstalledApp>): String {
  val scope = OpenWithScope.Platform(platform.slug)
  return opensIn(chainFor(scope, platform.slug, emptySet(), settings.launch, apps), apps)
    ?: "No app installed"
}

/** Where the A button sits, in words. */
internal val AButtonPosition.label: String
  get() =
    when (this) {
      AButtonPosition.South -> "Bottom"
      AButtonPosition.East -> "Right"
    }

/** Asks before turning on closing emulators. */
@Composable
internal fun CloseEmulatorsDialog(onTurnOn: () -> Unit, onDismissRequest: () -> Unit) {
  ConfirmDialog(
    "closeEmulators",
    "Turn on closing emulators?",
    "Turn on",
    onConfirm = onTurnOn,
    onDismissRequest = onDismissRequest,
    fact = "Uses root · Unsaved progress can be lost",
  )
}
