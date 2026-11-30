package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.ui.focus.FocusRoot
import dev.sargunv.handheld.ui.focus.FocusScope
import dev.sargunv.handheld.ui.input.TestActionInputRoot
import dev.sargunv.handheld.ui.press
import kotlin.test.Test
import kotlin.test.assertEquals

/** The keyboard's requests, in order. */
private class FakeKeyboard : SoftwareKeyboardController {
  val calls = mutableListOf<String>()

  override fun show() {
    calls += "show"
  }

  override fun hide() {
    calls += "hide"
  }
}

@OptIn(ExperimentalTestApi::class)
class TextFieldTest {
  @Test
  fun theKeyboardShowsWhileEditingAndGoesWhenItStops() = runComposeUiTest {
    val keyboard = FakeKeyboard()
    setContent {
      CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
        TestActionInputRoot {
          FocusRoot {
            DesignScreen {
              FocusScope {
                TextField(
                  "field",
                  rememberTextFieldState(),
                  label = "Title",
                  placeholder = "",
                  keyboardOptions = KeyboardOptions.Default,
                  onSubmit = {},
                )
              }
            }
          }
        }
      }
    }
    waitForIdle()
    assertEquals(emptyList(), keyboard.calls)
    // A starts editing, with the keyboard, and B stops it.
    press(Key.ButtonA)
    onNode(hasSetTextAction()).assertExists()
    assertEquals(listOf("show"), keyboard.calls)
    press(Key.ButtonB)
    onNode(hasSetTextAction()).assertDoesNotExist()
    assertEquals(listOf("show", "hide"), keyboard.calls)
  }

  @Test
  fun aTapOnClearEmptiesTheFieldWithoutEditingIt() = runComposeUiTest {
    val field = TextFieldState("mario")
    setContent {
      DesignScreen {
        TextField(
          "field",
          field,
          label = "Search",
          placeholder = "",
          keyboardOptions = KeyboardOptions.Default,
          onSubmit = {},
        )
      }
    }
    // Clear sits at the field's end.
    onNodeWithTag("field").performTouchInput { click(centerRight - Offset(8f, 0f)) }
    assertEquals("", field.text.toString())
    onNode(hasSetTextAction()).assertDoesNotExist()
  }
}
