package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import dev.sargunv.handheld.data.achievements.RetroAchievementsAccount
import dev.sargunv.handheld.data.achievements.RetroAchievementsSignIn.Attempt
import dev.sargunv.handheld.data.settings.AButtonPosition
import dev.sargunv.handheld.data.settings.AchievementSettings
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.ButtonKind
import dev.sargunv.handheld.ui.design.ConfirmDialog
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextField
import dev.sargunv.handheld.ui.design.ToggleRow
import dev.sargunv.handheld.ui.focus.LocalFocusScope
import dev.sargunv.handheld.ui.places.AppState
import kotlinx.coroutines.launch

/**
 * The Built-in player section: where the A button sits, and on platforms that offer achievements,
 * the RetroAchievements account.
 */
internal fun LazyListScope.builtInPlayer(
  state: AppState,
  settings: Settings,
  signedIn: RetroAchievementsAccount?,
  attempt: Attempt?,
  open: (SettingsDialog) -> Unit,
) {
  item(key = "aButton") {
    AButtonPositionRow(settings.input.aButtonPosition) { position ->
      state.data.settings.update { it.copy(input = it.input.copy(aButtonPosition = position)) }
    }
  }
  if (state.retroAchievements == null) return
  settingsHeading("retroAchievements", "RetroAchievements")
  retroAchievements(state, settings.achievements, signedIn, attempt, open)
}

/**
 * The RetroAchievements settings: the [signedIn] account and hardcore mode, or the sign-in, with
 * how its last [attempt] went.
 */
private fun LazyListScope.retroAchievements(
  state: AppState,
  settings: AchievementSettings,
  signedIn: RetroAchievementsAccount?,
  attempt: Attempt?,
  open: (SettingsDialog) -> Unit,
) {
  val account = state.retroAchievements ?: return
  if (signedIn != null) {
    item(key = "account") { SettingRow("settings:ra:account", "Account", signedIn.username) }
    item(key = "hardcore") {
      HardcoreRow(settings.hardcore) { on ->
        state.data.settings.update { it.copy(achievements = it.achievements.copy(hardcore = on)) }
      }
    }
    item(key = "signOut") {
      SettingRow(
        "settings:ra:signOut",
        "Sign out",
        null,
        onConfirm = { open(SettingsDialog.SignOutOfRetroAchievements) },
      )
    }
    return
  }
  item(key = "username") {
    val focus = LocalFocusScope.current
    val scope = rememberCoroutineScope()
    TextField(
      key = "settings:ra:username",
      field = account.usernameField,
      label = "Username",
      placeholder = "Username",
      keyboardOptions =
        KeyboardOptions(
          autoCorrectEnabled = false,
          keyboardType = KeyboardType.Ascii,
          imeAction = ImeAction.Next,
        ),
      // Next goes on to the password.
      onSubmit = { scope.launch { focus?.focus("settings:ra:password") } },
      modifier = FieldModifier,
    )
  }
  item(key = "password") {
    TextField(
      key = "settings:ra:password",
      field = account.passwordField,
      label = "Password",
      placeholder = "Password",
      keyboardOptions =
        KeyboardOptions(
          autoCorrectEnabled = false,
          keyboardType = KeyboardType.Password,
          imeAction = ImeAction.Done,
        ),
      onSubmit = account::submit,
      modifier = FieldModifier,
      secure = true,
    )
  }
  item(key = "signIn") {
    Button(
      "settings:ra:signIn",
      "Sign in",
      account::submit,
      Modifier.padding(vertical = Space.s),
      kind = ButtonKind.Primary,
      enabled = attempt != Attempt.Running,
    )
  }
  val status = account.status(attempt)
  if (status != null) {
    item(key = "status") {
      Text(
        status,
        Modifier.padding(vertical = Space.s).testTag("settings:ra:status").semantics {
          liveRegion = LiveRegionMode.Polite
        },
        color = if (attempt is Attempt.Failed) Design.colors.fail else Design.colors.ink,
      )
    }
  }
}

/**
 * Where the A button sits, [position], which confirming switches through [onChange]. The built-in
 * player's RetroPad is positional, so it maps the face buttons by where they sit. Settings and the
 * quick menu both show it.
 */
@Composable
internal fun AButtonPositionRow(position: AButtonPosition, onChange: (AButtonPosition) -> Unit) {
  val other =
    when (position) {
      AButtonPosition.South -> AButtonPosition.East
      AButtonPosition.East -> AButtonPosition.South
    }
  SettingRow(
    "settings:aButton",
    "A button position",
    position.label,
    onConfirm = { onChange(other) },
  )
}

/**
 * RetroAchievements' hardcore mode, [on] or off, which [onToggle] changes, over its [consequence].
 * Settings and the quick menu both show it.
 */
@Composable
internal fun HardcoreRow(
  on: Boolean,
  consequence: String = HARDCORE_CONSEQUENCE,
  onToggle: (Boolean) -> Unit,
) {
  ToggleRow(
    "settings:ra:hardcore",
    "Hardcore mode",
    on,
    onToggle = onToggle,
    consequence = consequence,
  )
}

/** Where the A button sits, in words. */
internal val AButtonPosition.label: String
  get() =
    when (this) {
      AButtonPosition.South -> "Bottom"
      AButtonPosition.East -> "Right"
    }

/** What hardcore mode costs, which its name doesn't say. */
internal const val HARDCORE_CONSEQUENCE = "No save states or fast forward"

/**
 * Why turning hardcore on mid-game changes nothing yet: RetroAchievements only lets a game enter it
 * as it starts.
 */
internal const val HARDCORE_AT_RESTART = "Applies when the game restarts"

private val FieldModifier = Modifier.fillMaxWidth().padding(vertical = Space.xs)

/** Asks before signing out of RetroAchievements. */
@Composable
internal fun RetroAchievementsSignOutDialog(onSignOut: () -> Unit, onDismissRequest: () -> Unit) {
  ConfirmDialog(
    "raSignOut",
    "Sign out of RetroAchievements?",
    "Sign out",
    onConfirm = onSignOut,
    onDismissRequest = onDismissRequest,
  )
}
