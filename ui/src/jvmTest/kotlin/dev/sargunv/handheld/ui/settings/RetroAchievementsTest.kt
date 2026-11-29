package dev.sargunv.handheld.ui.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.SecretStore
import dev.sargunv.handheld.data.Vault
import dev.sargunv.handheld.data.achievements.RetroAchievementsAccount
import dev.sargunv.handheld.data.achievements.RetroAchievementsClient
import dev.sargunv.handheld.data.achievements.RetroAchievementsSignIn
import dev.sargunv.handheld.data.httpClient
import dev.sargunv.handheld.data.settings.AchievementSettings
import dev.sargunv.handheld.ui.awaitFocused
import dev.sargunv.handheld.ui.awaitText
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.press
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalTestApi::class)
class RetroAchievementsTest {
  private val temp = TemporaryFolder().apply { create() }

  private val vault = Vault.InMemory<RetroAchievementsAccount>()

  /** The app's scope, which the RetroAchievements sign-in runs in. */
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  @AfterTest
  fun cleanUp() {
    scope.cancel()
    temp.delete()
  }

  /**
   * Opens the Built-in player section, whose RetroAchievements server [accepts] the password or
   * refuses it once [answer] completes, keeping the account in [accounts].
   */
  private fun ComposeUiTest.launch(
    accepts: Boolean,
    answer: CompletableDeferred<Unit> = CompletableDeferred(Unit),
    accounts: Vault<RetroAchievementsAccount> = vault,
  ): HandheldData {
    val client =
      RetroAchievementsClient(
        "HandheldLauncher/test rcheevos/12.5",
        httpClient(
          MockEngine {
            answer.await()
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            if (accepts) {
              respond("""{"Success":true,"User":"Player","Token":"ra_token"}""", headers = json)
            } else {
              respond(
                """{"Success":false,"Status":401,"Code":"invalid_credentials",
                "Error":"Invalid user/password combination. Please try again."}""",
                HttpStatusCode.Unauthorized,
                json,
              )
            }
          },
        ),
      )
    val data =
      launchApp(
        temp,
        retroAchievements = RetroAchievementsSignIn(SecretStore(accounts), client, scope),
        open = OpenTarget.Settings(SettingsSection.BuiltInPlayer),
      )
    awaitFocused("settings:BuiltInPlayer")
    return data
  }

  /** Types into the username and password fields, then presses Sign in. */
  private fun ComposeUiTest.signIn(username: String, password: String) {
    enterUsername()
    for ((tag, text) in
      listOf("settings:ra:username" to username, "settings:ra:password" to password)) {
      awaitFocused(tag)
      press(Key.ButtonA)
      onNode(hasSetTextAction()).performTextInput(text)
      press(listOf(Key.ButtonB, Key.DirectionDown))
    }
    awaitFocused("settings:ra:signIn")
    press(Key.ButtonA)
  }

  /** Moves focus into the section, past the A button's position to the username. */
  private fun ComposeUiTest.enterUsername() {
    press(Key.DirectionRight)
    awaitFocused("settings:aButton")
    press(Key.DirectionDown)
  }

  @Test
  fun signsInAndKeepsOnlyTheToken() = runComposeUiTest {
    val data = launch(accepts = true)
    signIn("player", "hunter2")
    awaitFocused("settings:ra:account")
    onNodeWithTag("settings:ra:account").assertTextEquals("Account", "Player")
    assertEquals(RetroAchievementsAccount("Player", "ra_token"), vault.read())

    onNodeWithTag("settings:ra:hardcore").assertIsOff()
    onNodeWithTag("settings:ra:hardcore").performSemanticsAction(SemanticsActions.OnClick)
    onNodeWithTag("settings:ra:hardcore").assertIsOn()
    waitForIdle()
    assertEquals(AchievementSettings(hardcore = true), data.settings.settings.value.achievements)

    // Signing out asks first.
    onNodeWithTag("settings:ra:signOut").performSemanticsAction(SemanticsActions.OnClick)
    awaitFocused("raSignOut:cancel")
    assertEquals(RetroAchievementsAccount("Player", "ra_token"), vault.read())
    press(listOf(Key.DirectionRight, Key.ButtonA))
    awaitFocused("settings:ra:username")
    assertNull(vault.read())
    // The password isn't kept, even in its field.
    onNodeWithTag("settings:ra:password").assertContentDescriptionEquals("Password: empty")
  }

  @Test
  fun finishesASignInAfterFocusLeavesTheSection() = runComposeUiTest {
    val held = CompletableDeferred<Unit>()
    launch(accepts = true, answer = held)
    signIn("player", "hunter2")
    awaitText("Signing in")
    press(listOf(Key.DirectionLeft, Key.DirectionUp))
    awaitFocused("settings:OpenWith")
    held.complete(Unit)
    waitUntil(timeoutMillis = 5_000) {
      vault.read() == RetroAchievementsAccount("Player", "ra_token")
    }
  }

  @Test
  fun nextOnTheUsernameGoesOnToThePassword() = runComposeUiTest {
    launch(accepts = true)
    enterUsername()
    awaitFocused("settings:ra:username")
    press(Key.ButtonA)
    onNode(hasSetTextAction()).performTextInput("player")
    onNode(hasSetTextAction()).performImeAction()
    awaitFocused("settings:ra:password")
  }

  @Test
  fun saysWhyASignInFailed() = runComposeUiTest {
    launch(accepts = false)
    signIn("player", "wrong")
    awaitText("Invalid user/password combination.")
    onNodeWithTag("settings:ra:status")
      .assertTextEquals("Sign-in failed · Invalid user/password combination. Please try again.")
    assertNull(vault.read())
    onNodeWithTag("settings:ra:password").assertContentDescriptionEquals("Password: empty")
  }

  @Test
  fun saysWhenASignInIsNotSaved() = runComposeUiTest {
    launch(
      accepts = true,
      accounts =
        object : Vault<RetroAchievementsAccount> by vault {
          override fun write(value: RetroAchievementsAccount) {
            throw IOException("Keystore unavailable")
          }
        },
    )
    signIn("player", "hunter2")
    awaitText("Sign-in not saved")
    onNodeWithTag("settings:ra:status").assertTextEquals("Sign-in not saved")
  }
}
