package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import dev.sargunv.handheld.data.auth.UploadAccess
import dev.sargunv.handheld.data.romm.RommAccount
import dev.sargunv.handheld.data.romm.SyncStatus
import dev.sargunv.handheld.ui.design.ConfirmDialog
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.design.ToggleRow
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.label

/**
 * The RomM section for [account], with what this sign-in may upload, or null while that's being
 * asked. A refused sign-in shows first, with [signInAgain].
 */
internal fun LazyListScope.romm(
  state: AppState,
  account: RommAccount,
  sync: SyncStatus,
  uploadAccess: UploadAccess?,
  open: (SettingsDialog) -> Unit,
  signInAgain: () -> Unit,
) {
  val credentials = account.credentials
  if (sync == SyncStatus.Unauthorized) {
    item(key = "signInAgain") {
      ListRow(
        "settings:romm:signInAgain",
        "Sign in again",
        detail = sync.label,
        onConfirm = signInAgain,
      )
    }
  }
  item(key = "server") { SettingRow("settings:romm:server", "Server", credentials.baseUrl) }
  item(key = "account") { SettingRow("settings:romm:account", "Account", credentials.username) }
  item(key = "uploads") {
    UploadsRow(uploadAccess, refused = sync == SyncStatus.Unauthorized, open)
  }
  item(key = "syncNow") {
    val syncing = sync == SyncStatus.Syncing || sync == SyncStatus.FirstSync
    SettingRow(
      "settings:romm:syncNow",
      "Sync now",
      null,
      enabled = !syncing,
      onConfirm = state.data.romm::syncNow,
    )
  }
  item(key = "signOut") {
    SettingRow(
      "settings:romm:signOut",
      "Sign out",
      null,
      onConfirm = { open(SettingsDialog.SignOut) },
    )
  }
}

/**
 * Whether uploads are allowed: on once they are, and off when this sign-in didn't ask, where
 * turning it on signs in again after asking. A [refused] sign-in offers to sign in again already.
 */
@Composable
private fun UploadsRow(access: UploadAccess?, refused: Boolean, open: (SettingsDialog) -> Unit) {
  val key = "settings:romm:uploads"
  when (access) {
    // RomM doesn't say what a pasted token may do, and nothing's known while it's asked.
    null,
    UploadAccess.Unknown -> SettingRow(key, "Allow uploads", access?.let { "Up to your API token" })
    UploadAccess.Allowed -> ToggleRow(key, "Allow uploads", checked = true, {}, enabled = false)
    UploadAccess.AccountMayNot ->
      ToggleRow(
        key,
        "Allow uploads",
        checked = false,
        {},
        consequence = "Not allowed for your account",
        enabled = false,
      )
    UploadAccess.NotRequested ->
      ToggleRow(
        key,
        "Allow uploads",
        checked = false,
        { open(SettingsDialog.AllowUploads) },
        consequence = "Signs in again",
        enabled = !refused,
      )
  }
}

/** What signing out leaves alone. */
internal const val KEPT_ON_DEVICE = "Games and saves stay on this device"

/** Asks before signing out of RomM. */
@Composable
internal fun SignOutDialog(onSignOut: () -> Unit, onDismissRequest: () -> Unit) {
  ConfirmDialog(
    "signOut",
    "Sign out?",
    "Sign out",
    onConfirm = onSignOut,
    onDismissRequest = onDismissRequest,
    fact = KEPT_ON_DEVICE,
  )
}
