package dev.sargunv.handheld.ui.input

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeyMappingTest {
  @Test
  fun padButtonsFollowAndroidsKeyCodes() {
    assertEquals(Action.Confirm, actionFor(Key.ButtonA))
    assertEquals(Action.Back, actionFor(Key.ButtonB))
    assertEquals(Action.Menu, actionFor(Key.ButtonX))
    assertEquals(Action.Search, actionFor(Key.ButtonY))
    assertEquals(Action.Options, actionFor(Key.ButtonSelect))
    assertEquals(Action.PreviousShelf, actionFor(Key.ButtonL1))
    assertEquals(Action.NextShelf, actionFor(Key.ButtonR1))
    assertEquals(Action.MainMenu, actionFor(Key.ButtonStart))
    assertEquals(Action.Left, actionFor(Key.DirectionLeft))
    assertNull(actionFor(Key.ButtonL2))
  }

  @Test
  fun keyboardKeysMeanActions() {
    assertEquals(Action.Confirm, actionFor(Key.Enter))
    assertEquals(Action.Confirm, actionFor(Key.DirectionCenter))
    assertEquals(Action.Back, actionFor(Key.Escape))
    assertEquals(Action.Back, actionFor(Key.Back))
    assertEquals(Action.Menu, actionFor(Key.Tab))
    assertEquals(Action.MainMenu, actionFor(Key.F1))
    assertEquals(Action.Options, actionFor(Key.F2))
    assertEquals(Action.Search, actionFor(Key.F3))
    assertNull(actionFor(Key.A))
  }
}
