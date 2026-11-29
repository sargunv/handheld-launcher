package dev.sargunv.handheld.ui.search

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.ui.awaitTag
import dev.sargunv.handheld.ui.awaitText
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.press
import kotlin.test.AfterTest
import kotlin.test.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalTestApi::class)
class SearchTest {
  private val temp = TemporaryFolder().apply { create() }

  @AfterTest fun cleanUp() = temp.delete()

  @Test
  fun yOpensSearchAndBackLeavesIt() = runComposeUiTest {
    launchApp(temp, open = OpenTarget.AtPlace(Place.Downloads))
    awaitTag("place:Downloads")
    press(Key.ButtonY)
    awaitText("Search")
    onNodeWithText("Search").assert(isHeading())
    // Y again doesn't stack another search.
    press(listOf(Key.ButtonY, Key.ButtonB))
    awaitTag("place:Downloads")
  }
}
