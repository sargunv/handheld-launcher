package dev.sargunv.handheld.ui.focus

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.ui.design.ScrollingPane
import dev.sargunv.handheld.ui.input.TestActionInputRoot
import dev.sargunv.handheld.ui.press
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FocusLazyTest {
  private fun ComposeUiTest.show(content: @Composable () -> Unit) {
    setContent { TestActionInputRoot { FocusRoot { FocusScope { content() } } } }
    waitForIdle()
  }

  @Composable
  private fun Item(key: String) {
    Box(Modifier.size(40.dp).testTag(key).focusItem(key))
  }

  @Test
  fun rowEndsAreWalls() = runComposeUiTest {
    show {
      Row {
        FocusLazyRow(Modifier.width(200.dp)) { items(listOf("a", "b", "c")) { Item(it) } }
        Item("beside")
      }
    }
    press(List(3) { Key.DirectionRight })
    onNodeWithTag("c").assertIsFocused()
  }

  @Test
  fun gridSidesAreWallsAndFocusDoesntWrapLines() = runComposeUiTest {
    show {
      Row {
        FocusLazyVerticalGrid(GridCells.Fixed(3), Modifier.width(150.dp)) {
          items((1..9).map { "g$it" }) { Item(it) }
        }
        Item("beside")
      }
    }
    press(List(4) { Key.DirectionRight })
    onNodeWithTag("g3").assertIsFocused()
    press(Key.DirectionDown)
    onNodeWithTag("g6").assertIsFocused()
  }

  @Test
  fun focusStaysInTheListWhenTheFocusedItemGoesAway() = runComposeUiTest {
    val keys = mutableStateListOf("a", "b", "c")
    show {
      Row {
        Item("beside")
        FocusLazyRow { items(keys, key = { it }) { Item(it) } }
      }
    }
    press(List(3) { Key.DirectionRight })
    onNodeWithTag("c").assertIsFocused()
    keys.remove("c")
    waitForIdle()
    onNodeWithTag("a").assertIsFocused()
  }

  @Test
  fun focusMovesToAnItemShowingWholeAfterASwipe() = runComposeUiTest {
    val list = LazyListState()
    show {
      FocusLazyColumn(Modifier.height(200.dp).testTag("list"), state = list) {
        items((0..29).map { "i$it" }) { Item(it) }
      }
    }
    onNodeWithTag("i0").assertIsFocused()
    onNodeWithTag("list").performTouchInput { swipeUp() }
    waitForIdle()
    // The swipe scrolled the first item away; focus is on one that shows whole, where it was left.
    assertTrue(list.firstVisibleItemIndex > 0)
    val bounds = onNode(isFocused()).fetchSemanticsNode().boundsInRoot
    val shown = onNodeWithTag("list").fetchSemanticsNode().boundsInRoot
    assertTrue(bounds.top >= shown.top && bounds.bottom <= shown.bottom)
    // Moving on goes from there, without pulling the list back.
    val first = list.firstVisibleItemIndex
    press(Key.DirectionDown)
    assertTrue(list.firstVisibleItemIndex >= first)
  }

  @Test
  fun aTapNearTheEdgeFocusesWithoutScrolling() = runComposeUiTest {
    val list = LazyListState()
    show {
      FocusLazyColumn(Modifier.height(200.dp), state = list) {
        items((0..29).map { "i$it" }) { Item(it) }
      }
    }
    // The last item showing whole, within the margin the controller keeps.
    val at = list.layoutInfo.visibleItemsInfo
    val last = at.last { it.offset + it.size <= list.layoutInfo.viewportEndOffset }
    onNodeWithTag("i${last.index}").performTouchInput { click() }
    waitForIdle()
    onNodeWithTag("i${last.index}").assertIsFocused()
    assertEquals(0, list.firstVisibleItemIndex)
    assertEquals(0, list.firstVisibleItemScrollOffset)
    // The controller keeps its margin again.
    press(Key.DirectionDown)
    assertTrue(list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
  }

  @Test
  fun focusFollowsTheScrollbar() = runComposeUiTest {
    val list = LazyListState()
    show {
      ScrollingPane(list, Modifier.height(200.dp).width(200.dp).testTag("pane")) { drags ->
        FocusLazyColumn(state = list, scrollbarDrags = drags) {
          items((0..29).map { "i$it" }) { Item(it) }
        }
      }
    }
    onNodeWithTag("i0").assertIsFocused()
    onNodeWithTag("scrollbar").performTouchInput {
      down(Offset(centerX, 24f))
      moveBy(Offset(0f, 60f))
      moveBy(Offset(0f, 60f))
      up()
    }
    waitForIdle()
    // The first item went with the drag; focus is on one that shows whole.
    assertTrue(list.firstVisibleItemIndex > 0)
    val bounds = onNode(isFocused()).fetchSemanticsNode().boundsInRoot
    val shown = onNodeWithTag("pane").fetchSemanticsNode().boundsInRoot
    assertTrue(bounds.top >= shown.top && bounds.bottom <= shown.bottom)
  }
}
