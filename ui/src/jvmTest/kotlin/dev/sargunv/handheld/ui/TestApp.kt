@file:OptIn(ExperimentalTestApi::class)

package dev.sargunv.handheld.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.Vault
import dev.sargunv.handheld.data.achievements.RetroAchievementsSignIn
import dev.sargunv.handheld.data.auth.DeviceDescription
import dev.sargunv.handheld.data.auth.RommCredentials
import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.ui.about.AppInfo
import dev.sargunv.handheld.ui.dualscreen.DualScreenLayout
import dev.sargunv.handheld.ui.game.AppCatalog
import dev.sargunv.handheld.ui.game.FakeLauncher
import dev.sargunv.handheld.ui.game.GameLauncher
import dev.sargunv.handheld.ui.game.RomHeaders
import dev.sargunv.handheld.ui.input.HeldKeys
import dev.sargunv.handheld.ui.input.trackHeldKeys
import dev.sargunv.handheld.ui.places.OpenTarget
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.rules.TemporaryFolder

/** The server the tests sign in to. */
internal const val TestServer = "https://romm.test"

/**
 * Shows the app, signed in to [TestServer] unless [credentials] says otherwise, with [settings],
 * and with its data and covers in new folders of [temp]. It shows [open] once signed in, and takes
 * each of [homePresses] as a press of HOME, and tells the time by [clock].
 *
 * @return the app's data, whose RomM client talks to [server], and whose settings change as the app
 *   changes them.
 */
internal fun ComposeUiTest.launchApp(
  temp: TemporaryFolder,
  server: () -> HttpClientEngine = fakeRomm { _, _ -> respondError(HttpStatusCode.NotFound) },
  credentials: Vault<RommCredentials> =
    Vault.InMemory(RommCredentials(TestServer, "rmm_token", 1, "player")),
  library: LibraryCache = LibraryCache.open(path = null),
  storage: List<StorageTarget> = emptyList(),
  settings: Settings = Settings(),
  launcher: GameLauncher = GameLauncher.Unsupported,
  apps: AppCatalog = AppCatalog.None,
  romHeaders: RomHeaders = RomHeaders.None,
  appInfo: AppInfo = AppInfo.Unknown,
  retroAchievements: RetroAchievementsSignIn? = null,
  open: OpenTarget? = null,
  homePresses: Flow<Unit> = emptyFlow(),
  layout: DualScreenLayout = DualScreenLayout.Frame,
  clock: Clock = Clock.System,
): HandheldData {
  lateinit var data: HandheldData
  setContent {
    val heldKeys = remember { HeldKeys() }
    val scope = rememberCoroutineScope()
    data = remember {
      val dataDir = temp.newFolder()
      HandheldData(
          credentials = credentials,
          library = library,
          dataDir = dataDir,
          cacheDir = dataDir,
          settingsFile = dataDir.resolve("settings.json"),
          storage = { storage },
          scope = scope,
          engine = server(),
          clock = clock,
        )
        .also {
          it.settings.update { settings }
          (launcher as? FakeLauncher)?.plays = it.adopter.unfinished
        }
    }
    App(
      layout,
      heldKeys,
      data,
      remember {
        AppPlatform(
          DeviceDescription("install-1", "Test device", "test", null),
          launcher,
          apps,
          romHeaders,
          retroAchievements,
          appInfo,
        )
      },
      remember { temp.newFolder() },
      Modifier.trackHeldKeys(heldKeys),
      openRequests = remember { if (open != null) flowOf(open) else emptyFlow() },
      homePresses = homePresses,
    )
  }
  return data
}

/** Presses each key in turn. */
internal fun ComposeUiTest.press(keys: List<Key>) {
  for (key in keys) {
    // The key goes up once the screen settles: the test tracks held keys through the focused
    // element, and a screen change can leave nothing focused for a moment.
    onRoot().performKeyInput { keyDown(key) }
    waitForIdle()
    onRoot().performKeyInput { keyUp(key) }
    waitForIdle()
  }
}

internal fun ComposeUiTest.press(key: Key) = press(listOf(key))

internal fun ComposeUiTest.awaitTag(tag: String) {
  waitUntil(timeoutMillis = 5_000) {
    onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
  }
  waitForIdle()
}

/** Waits for an element that shows [text], or a part of it. */
internal fun ComposeUiTest.awaitText(text: String) {
  waitUntil(timeoutMillis = 5_000) {
    onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
  }
  waitForIdle()
}

internal fun ComposeUiTest.awaitFocused(tag: String) {
  waitUntil(timeoutMillis = 5_000) {
    onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().isNotEmpty()
  }
}

/** Waits for [tag] to show, and checks that it has focus. */
internal fun ComposeUiTest.assertFocused(tag: String) {
  awaitTag(tag)
  onNodeWithTag(tag).assertIsFocused()
}
