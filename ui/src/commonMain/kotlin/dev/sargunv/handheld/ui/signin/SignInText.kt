package dev.sargunv.handheld.ui.signin

import androidx.compose.ui.platform.Clipboard
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.ui.labelled
import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl

/**
 * The server address the user typed, as a URL to sign in to, or null when it isn't one. An address
 * without a scheme gets https.
 */
internal fun serverUrl(input: String): String? {
  val trimmed = input.trim().trimEnd('/')
  if (trimmed.isEmpty()) return null
  val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
  val url = parseUrl(withScheme) ?: return null
  if (url.protocol != URLProtocol.HTTP && url.protocol != URLProtocol.HTTPS) return null
  if (url.host.isEmpty()) return null
  return withScheme
}

internal enum class SignInMethod {
  Code,
  Token,
}

/**
 * What went wrong signing in to [baseUrl] by [method]: what failed, then the reason, in RomM's own
 * words when it gave some.
 */
internal fun signInErrorMessage(
  error: RommException,
  baseUrl: String,
  method: SignInMethod,
): String =
  when (error) {
    is RommException.Unreachable -> "Unreachable · $baseUrl"
    is RommException.Unauthorized,
    is RommException.Forbidden ->
      labelled(
        when (method) {
          SignInMethod.Code -> "Sign-in refused"
          SignInMethod.Token -> "Token refused"
        },
        error.detail,
      )
    is RommException.DeviceAuthExpired -> "Code expired"
    is RommException.DeviceAuthDenied -> "Sign-in denied"
    is RommException.NotFound,
    is RommException.InvalidResponse ->
      when (method) {
        SignInMethod.Code -> "No code sign-in · $baseUrl"
        SignInMethod.Token -> "Not a RomM server · $baseUrl"
      }
    is RommException.RateLimited -> labelled("Server busy", error.detail)
    is RommException.ServerError -> labelled("Server error ${error.status}", error.detail)
    is RommException.ClientError -> labelled("Sign-in failed", error.message)
  }

/** The clipboard's text, or null when it holds none. */
internal expect suspend fun Clipboard.readText(): String?
