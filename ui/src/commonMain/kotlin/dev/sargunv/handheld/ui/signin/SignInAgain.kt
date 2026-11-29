package dev.sargunv.handheld.ui.signin

import androidx.compose.runtime.Composable
import dev.sargunv.handheld.ui.design.ConfirmDialog

/** Why a sign-in whose approval left uploading out can't upload games. */
internal const val UPLOADS_NOT_GRANTED = "Uploads not allowed by this sign-in"

/** Why an account that may not upload games can't, which signing in again doesn't change. */
internal const val UPLOADS_NOT_FOR_ACCOUNT = "Uploads not allowed for your RomM account"

/**
 * Offers to sign in again, to the same server, keeping the device's games, saves and settings.
 * [reason] says why it's offered, such as RomM's refusal of an upload.
 */
@Composable
internal fun SignInAgainDialog(
  reason: String,
  onSignInAgain: () -> Unit,
  onDismissRequest: () -> Unit,
) {
  ConfirmDialog(
    "signInAgain",
    "Sign in again?",
    "Sign in again",
    onConfirm = onSignInAgain,
    onDismissRequest = onDismissRequest,
    fact = reason,
    cancelLabel = "Not now",
  )
}
