package dev.sargunv.handheld.ui.about

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.ui.awaitFocused
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.press
import kotlin.test.AfterTest
import kotlin.test.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalTestApi::class)
class AboutTest {
  private val temp = TemporaryFolder().apply { create() }

  @AfterTest fun cleanUp() = temp.delete()

  /** Two components, the second with a licence longer than the screen. */
  private val components =
    """
    {
      "libraries": [
        {"uniqueId": "org.example:beta", "name": "beta", "artifactVersion": "2.0",
         "description": "The second one.", "licenses": ["Apache-2.0"]},
        {"uniqueId": "crates.io:alpha@1.0.0", "name": "Alpha", "artifactVersion": "1.0.0",
         "licenses": ["crate-MIT-1"]}
      ],
      "licenses": {
        "Apache-2.0": {"name": "Apache License 2.0", "spdxId": "Apache-2.0",
                       "content": "${(1..200).joinToString("\\n\\n") { "Paragraph $it" }}"},
        "crate-MIT-1": {"name": "MIT License", "spdxId": "MIT", "content": "Copyright Alpha"}
      }
    }
    """

  private fun ComposeUiTest.isFocused(tag: String) =
    onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().isNotEmpty()

  @Test
  fun opensFromSettingsAndShowsEachComponentsLicence() = runComposeUiTest {
    // The server is out of reach, so the places show nothing to focus.
    launchApp(temp, appInfo = AppInfo("1.2.3") { components })
    waitUntil(timeoutMillis = 5_000) {
      onAllNodes(hasText("Offline")).fetchSemanticsNodes().isNotEmpty()
    }
    press(Key.ButtonStart)
    awaitFocused("main:Home")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.ButtonA))
    awaitFocused("settings:Controls")
    repeat(6) { if (!isFocused("settings:About")) press(Key.DirectionDown) }
    onNodeWithTag("settings:About").assertIsFocused()
    press(Key.DirectionRight)
    awaitFocused("settings:about:version")
    repeat(4) { if (!isFocused("settings:about:open")) press(Key.DirectionDown) }
    onNodeWithTag("settings:about:open").assertIsFocused()
    press(Key.ButtonA)

    // The components come by name, whatever their case, and the first one has focus.
    awaitFocused("component:crates.io:alpha@1.0.0")
    onNodeWithText("About").assert(isHeading())
    onNodeWithTag("about:version").assertTextEquals("Version", "1.2.3")
    onNodeWithTag("about:source").assertTextEquals("Source", SourceUrl.removePrefix("https://"))
    onNodeWithTag("component:crates.io:alpha@1.0.0").assertTextEquals("Alpha", "MIT", "1.0.0")
    onNodeWithTag("component:org.example:beta").assertTextEquals("beta", "Apache-2.0", "2.0")
    // The lower screen describes the focused component.
    onNodeWithTag("about:licence").assertTextEquals("Licence", "MIT License")

    press(Key.DirectionDown)
    onNodeWithTag("component:org.example:beta").assertIsFocused()
    onNodeWithText("The second one.").assertExists()
    onNodeWithTag("about:licence").assertTextEquals("Licence", "Apache License 2.0")

    press(Key.ButtonA)
    awaitFocused("licence")
    onNodeWithTag("licence:Apache-2.0").assert(isHeading())
    // The lower screen still describes the component.
    onNodeWithTag("about:licence").assertTextEquals("Licence", "Apache License 2.0")
    // Down scrolls a little and R a page, past the start.
    press(Key.DirectionDown)
    onNodeWithText("Paragraph 1").assertExists()
    press(listOf(Key.ButtonR1, Key.ButtonR1))
    onAllNodesWithText("Paragraph 1").fetchSemanticsNodes().let { check(it.isEmpty()) }
    onNodeWithTag("licence").assertIsFocused()

    // Back returns to the component it showed, then to the places.
    press(Key.ButtonB)
    awaitFocused("component:org.example:beta")
    press(Key.ButtonB)
    waitUntil(timeoutMillis = 5_000) {
      onAllNodesWithText("Third-party components").fetchSemanticsNodes().isEmpty()
    }
    onAllNodesWithText("The second one.").fetchSemanticsNodes().let { check(it.isEmpty()) }
  }
}
