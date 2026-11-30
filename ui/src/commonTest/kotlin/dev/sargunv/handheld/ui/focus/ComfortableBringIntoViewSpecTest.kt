package dev.sargunv.handheld.ui.focus

import kotlin.test.Test
import kotlin.test.assertEquals

class ComfortableBringIntoViewSpecTest {
  private val spec = ComfortableBringIntoViewSpec()

  @Test
  fun itemWellInsideTheViewportDoesntScroll() {
    assertEquals(
      0f,
      spec.calculateScrollDistance(offset = 300f, size = 100f, containerSize = 1000f),
    )
  }

  @Test
  fun itemNearTheEndScrollsToLeaveAMargin() {
    // The item ends at 950; with a 200 margin it should end at 800.
    assertEquals(
      150f,
      spec.calculateScrollDistance(offset = 850f, size = 100f, containerSize = 1000f),
    )
  }

  @Test
  fun itemNearTheStartScrollsToLeaveAMargin() {
    assertEquals(
      -150f,
      spec.calculateScrollDistance(offset = 50f, size = 100f, containerSize = 1000f),
    )
  }

  @Test
  fun marginShrinksForItemsTooBigToHaveIt() {
    // An 800 item in a 1000 viewport only has room for 100 on each side, so one ending at 1050
    // scrolls to end at 900.
    assertEquals(
      150f,
      spec.calculateScrollDistance(offset = 250f, size = 800f, containerSize = 1000f),
    )
  }

  @Test
  fun itemLargerThanTheViewportRestsWhereverItCoversIt() {
    // Any offset that leaves the item covering the whole viewport is a resting position, so the
    // scroll animation settles instead of chasing the far edge.
    for (offset in listOf(0f, -30f, -60f)) {
      assertEquals(
        0f,
        spec.calculateScrollDistance(offset = offset, size = 160f, containerSize = 100f),
        "offset $offset",
      )
    }
  }

  @Test
  fun itemLargerThanTheViewportScrollsToItsNearestEdge() {
    // Coming in from the end, its start lines up with the viewport's start.
    assertEquals(
      40f,
      spec.calculateScrollDistance(offset = 40f, size = 160f, containerSize = 100f),
    )
    // Coming in from the start, its end lines up with the viewport's end.
    assertEquals(
      -40f,
      spec.calculateScrollDistance(offset = -100f, size = 160f, containerSize = 100f),
    )
  }

  @Test
  fun rowScrollsOnlyWithinItsItemsMarginOfAnEnd() {
    val row = ComfortableBringIntoViewSpec(itemsMargin = 1.5f)
    // 150 of room is kept at each end: an item ending at 800 rests, one ending at 900 scrolls.
    assertEquals(0f, row.calculateScrollDistance(offset = 700f, size = 100f, containerSize = 1000f))
    assertEquals(
      50f,
      row.calculateScrollDistance(offset = 800f, size = 100f, containerSize = 1000f),
    )
  }
}
