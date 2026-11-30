package dev.sargunv.handheld.ui.signin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.navigation3.runtime.NavEntry
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.auth.DeviceDescription
import dev.sargunv.handheld.data.auth.RommSignIn
import dev.sargunv.handheld.data.romm.DeviceCode
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.ui.about.AboutScreen
import dev.sargunv.handheld.ui.about.AboutSecondary
import dev.sargunv.handheld.ui.about.LicenceScreen
import dev.sargunv.handheld.ui.design.Button
import dev.sargunv.handheld.ui.design.ButtonKind
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.HintBar
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PageHeader
import dev.sargunv.handheld.ui.design.PlateSlot
import dev.sargunv.handheld.ui.design.QrCode
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextField
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.focus.HelpHolder
import dev.sargunv.handheld.ui.focus.help
import dev.sargunv.handheld.ui.input.Action
import dev.sargunv.handheld.ui.input.Hint
import dev.sargunv.handheld.ui.navigation.NavigationHost
import dev.sargunv.handheld.ui.navigation.Navigator
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.settings.SettingsPage
import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl
import kotlinx.coroutines.launch
import kotlinx.io.IOException

/** The steps of signing in, and the screens that need no server, over them. */
sealed interface SignInScreen {
  /** The server's address. */
  data object Address : SignInScreen

  /** A code to approve from another device: the usual way in. */
  data class Code(val baseUrl: String) : SignInScreen

  /** A pasted client API token: the fallback. */
  data class Token(val baseUrl: String) : SignInScreen

  /** Settings, with only the sections that need no server. */
  data object Settings : SignInScreen

  /** About the app, from Settings. */
  data object About : SignInScreen

  /** The licence texts of the component [componentId], from About. */
  data class Licence(val componentId: String, val name: String) : SignInScreen
}

/**
 * State the sign-in's two screens share.
 *
 * @param address the server's address to start with, such as the one the device signed out of.
 */
@Stable
class SignInState(
  internal val signIn: RommSignIn,
  internal val device: DeviceDescription,
  address: String = "",
) {
  val navigator = Navigator<SignInScreen>(SignInScreen.Address)
  internal val address = TextFieldState(address)
  internal val help = HelpHolder()

  /** Shows Settings: over the sign-in step that shows, or back from the screens over it. */
  fun showSettings() {
    val settings = navigator.backStack.indexOf(SignInScreen.Settings)
    if (settings < 0) navigator.push(SignInScreen.Settings)
    else while (navigator.backStack.lastIndex > settings) navigator.back()
  }

  /** Shows Settings, as Start does, or while it or a screen over it shows, leaves them. */
  fun toggleSettings() {
    if (SignInScreen.Settings in navigator.backStack) closeSettings() else showSettings()
  }

  /** Leaves Settings and the screens over it, back to the sign-in step under them. */
  fun closeSettings() {
    val settings = navigator.backStack.indexOf(SignInScreen.Settings)
    if (settings >= 0) while (navigator.backStack.size > settings) navigator.back()
  }
}

/** The sign-in's top screen. */
@Composable
fun SignInPrimary(state: AppState) {
  val signIn = state.signIn
  val navigator = signIn.navigator
  NavigationHost(navigator, Modifier.fillMaxSize()) { screen ->
    when (screen) {
      SignInScreen.Address -> NavEntry(screen) { AddressScreen(signIn) }
      is SignInScreen.Code -> NavEntry(screen) { CodeScreen(signIn, screen.baseUrl) }
      is SignInScreen.Token -> NavEntry(screen) { TokenScreen(signIn, screen.baseUrl) }
      SignInScreen.Settings ->
        NavEntry(screen) { SettingsScreen(state) { navigator.push(SignInScreen.About) } }
      SignInScreen.About ->
        NavEntry(screen) {
          AboutScreen(state) { navigator.push(SignInScreen.Licence(it.uniqueId, it.name)) }
        }
      is SignInScreen.Licence ->
        NavEntry(screen) { LicenceScreen(state, screen.componentId, screen.name) }
    }
  }
}

/**
 * The sign-in's bottom screen: what the focused item is for, or what About shows. On Settings it's
 * empty, as once signed in. On the sign-in's steps, its shortcut shows Settings, as Start does.
 */
@Composable
fun SignInSecondary(state: AppState) {
  val screen = state.signIn.navigator.current
  val step =
    screen is SignInScreen.Address || screen is SignInScreen.Code || screen is SignInScreen.Token
  LowerPage(
    shortcuts = {
      if (step) {
        TouchButton(PlateSlot.Third, "Settings", state.signIn::showSettings, tag = "touch:settings")
      }
    },
  ) {
    when (screen) {
      SignInScreen.Settings -> Unit
      SignInScreen.About -> AboutSecondary(state)
      is SignInScreen.Licence -> AboutSecondary(state, screen.componentId)
      else ->
        state.signIn.help.shown?.let { help ->
          Text(help.label, Modifier.semantics { heading() }, role = TextRole.Display)
          Text(help.text, role = TextRole.Body)
        }
    }
  }
}

/** Settings under a header that names it, as the places show it once signed in. */
@Composable
private fun SettingsScreen(state: AppState, onAbout: () -> Unit) {
  Column(Modifier.fillMaxSize()) {
    PageHeader(
      Place.Settings.title,
      titleModifier = Modifier.testTag("place:${Place.Settings.name}"),
    )
    Box(Modifier.fillMaxWidth().weight(1f)) { SettingsPage(state, onAbout) }
  }
}

@Composable
private fun AddressScreen(state: SignInState) {
  var error by remember { mutableStateOf<String?>(null) }
  fun next() {
    val url = serverUrl(state.address.text.toString())
    error = if (url == null) "Valid server address required" else null
    if (url != null) state.navigator.push(SignInScreen.Code(url))
  }
  SignInPage("Sign in to RomM", canGoBack = false) {
    TextField(
      key = "address",
      field = state.address,
      modifier =
        Modifier.fillMaxWidth()
          .help(state.help, "address", "Server address", "The address RomM opens at in a browser"),
      placeholder = "romm.example.com",
      label = "Server address",
      keyboardOptions =
        KeyboardOptions(
          autoCorrectEnabled = false,
          keyboardType = KeyboardType.Uri,
          imeAction = ImeAction.Go,
        ),
      onSubmit = ::next,
    )
    UnencryptedNote(serverUrl(state.address.text.toString()))
    error?.let { Failure(it) }
    Button(
      "continue",
      "Continue",
      onConfirm = ::next,
      modifier =
        Modifier.help(
          state.help,
          "continue",
          "Continue",
          "Approve a code in RomM on another device",
        ),
      kind = ButtonKind.Primary,
    )
  }
}

@Composable
private fun CodeScreen(state: SignInState, baseUrl: String) {
  var attempt by remember { mutableIntStateOf(0) }
  var code by remember { mutableStateOf<DeviceCode?>(null) }
  var error by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(attempt) {
    code = null
    error = null
    try {
      state.signIn.withDeviceCode(baseUrl, state.device) { code = it }
    } catch (e: RommException) {
      error = signInErrorMessage(e, baseUrl, SignInMethod.Code)
    } catch (e: IOException) {
      log.w(e) { "Saving the sign-in failed" }
      error = SIGN_IN_NOT_SAVED
    }
  }
  SignInPage("Approve this device", canGoBack = true, width = null) {
    val shown = code
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xxl)) {
      Column(
        Modifier.weight(1f, fill = false),
        verticalArrangement = Arrangement.spacedBy(Space.l),
      ) {
        if (shown != null) {
          Labelled("Open") {
            // The whole address, code and all: RomM's page takes the code only from its address,
            // with no field to type it into.
            Text(shown.verificationUrl, role = TextRole.Item)
          }
          Labelled("Code") {
            Text(
              shown.userCode,
              // Spelled out, a character at a time, the way it's typed.
              Modifier.semantics { contentDescription = shown.userCode.toList().joinToString(" ") },
              role = TextRole.Display,
              maxLines = 1,
            )
          }
        }
        when {
          error != null -> Failure(error.orEmpty())
          shown == null -> Text("Getting a code", role = TextRole.Body, quiet = true)
          else -> Text("Waiting for approval", role = TextRole.Body, quiet = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
          if (error != null) {
            Button("retry", "Get a new code", onConfirm = { attempt++ }, kind = ButtonKind.Primary)
          }
          Button(
            "token",
            "Use an API token",
            onConfirm = { state.navigator.push(SignInScreen.Token(baseUrl)) },
            modifier = Modifier.help(state.help, "token", "Use an API token", TOKEN_HELP),
          )
        }
      }
      if (shown != null) {
        QrCode(
          shown.verificationUrl,
          Design.metrics.qrCodeSize,
          description = "QR code of the address to open",
        )
      }
    }
  }
}

@Composable
private fun TokenScreen(state: SignInState, baseUrl: String) {
  var error by remember { mutableStateOf<String?>(null) }
  var checking by remember { mutableStateOf(false) }
  // Each visit starts empty, so a token typed for one server isn't sent to another.
  val field = remember { TextFieldState() }
  val scope = rememberCoroutineScope()
  val clipboard = LocalClipboard.current
  fun submit() {
    if (checking) return
    val token = field.text.toString()
    if (token.isBlank()) {
      error = "Token required"
      return
    }
    error = null
    checking = true
    scope.launch {
      try {
        state.signIn.withToken(baseUrl, token)
      } catch (e: RommException) {
        error = signInErrorMessage(e, baseUrl, SignInMethod.Token)
      } catch (e: IOException) {
        log.w(e) { "Saving the sign-in failed" }
        error = SIGN_IN_NOT_SAVED
      } finally {
        checking = false
      }
    }
  }
  SignInPage("Sign in with an API token", canGoBack = true) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(Space.m),
      verticalAlignment = Alignment.Bottom,
    ) {
      TextField(
        key = "token",
        field = field,
        modifier =
          Modifier.weight(1f)
            .help(state.help, "token", "API token", "A client API token from RomM, for $baseUrl"),
        placeholder = "rmm_…",
        label = "Client API token",
        secure = true,
        keyboardOptions =
          KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
          ),
        onSubmit = ::submit,
      )
      Button(
        "paste",
        "Paste",
        onConfirm = {
          scope.launch {
            val text = clipboard.readText()?.trim()
            if (text.isNullOrEmpty()) {
              error = "Clipboard empty"
            } else {
              field.setTextAndPlaceCursorAtEnd(text)
              error = null
            }
          }
        },
      )
    }
    UnencryptedNote(baseUrl)
    when {
      checking -> Text("Checking token", role = TextRole.Body, quiet = true)
      error != null -> Failure(error.orEmpty())
    }
    Button("sign-in", "Sign in", onConfirm = ::submit, kind = ButtonKind.Primary)
  }
}

private const val TOKEN_HELP = "Signs in with a client API token from RomM"

internal const val SIGN_IN_NOT_SAVED = "Sign-in not saved"

/**
 * Says that the server at [url] isn't encrypted, when it isn't. Plain HTTP is allowed, for a server
 * on a private network or a tailnet.
 */
@Composable
private fun UnencryptedNote(url: String?) {
  if (url != null && parseUrl(url)?.protocol == URLProtocol.HTTP) {
    Text("Unencrypted connection", role = TextRole.Body, quiet = true)
  }
}

/** What failed, which a screen reader says as soon as it shows. */
@Composable
private fun Failure(text: String) {
  Text(
    text,
    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    role = TextRole.Body,
    color = Design.colors.fail,
  )
}

/** A fact with its [label] above it, as a field's is. */
@Composable
private fun Labelled(label: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    Text(label, role = TextRole.Small, quiet = true)
    content()
  }
}

/**
 * A sign-in step: its [title] and [content] as one group in the middle of the page, no wider than a
 * form, or as wide as its content when [width] is null, and the button hints.
 */
@Composable
private fun SignInPage(
  title: String,
  canGoBack: Boolean,
  width: Dp? = Design.metrics.formWidth,
  content: @Composable () -> Unit,
) {
  Column(Modifier.fillMaxSize()) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
      // At least the page's height, so a short group sits in the middle and a tall one scrolls.
      Box(
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .heightIn(min = maxHeight)
          .padding(horizontal = Design.metrics.pageMargin, vertical = Space.l),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          if (width != null) Modifier.widthIn(max = width) else Modifier,
          verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
          Text(title, Modifier.semantics { heading() }, role = TextRole.Title, maxLines = 1)
          content()
        }
      }
    }
    HintBar(
      buildList {
        add(Hint(Action.Confirm, "Choose"))
        if (canGoBack) add(Hint(Action.Back, "Back"))
        add(Hint(Action.Home, "Settings"))
      },
    )
  }
}

private val log = Logger.withTag("SignInScreens")
