package dev.sargunv.handheld.data.settings

import dev.sargunv.handheld.data.settings.HomeShelf.Collections
import dev.sargunv.handheld.data.settings.HomeShelf.Platforms
import dev.sargunv.handheld.data.settings.HomeShelf.RecentlyAdded
import dev.sargunv.handheld.data.settings.HomeShelf.RecentlyPlayed
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeSettingsTest {
  @Test
  fun showsEveryShelfByDefault() {
    assertEquals(
      listOf(RecentlyPlayed, Platforms, Collections, RecentlyAdded),
      HomeSettings().visible,
    )
  }

  @Test
  fun aShelfTheStoredOrderMissesGoesLast() {
    assertEquals(
      listOf(Collections, RecentlyPlayed, Platforms, RecentlyAdded),
      HomeSettings(order = listOf(Collections, RecentlyPlayed)).visible,
    )
  }

  @Test
  fun hidesAndShowsAShelfInItsPlace() {
    val hidden = HomeSettings().hide(Collections)
    assertEquals(listOf(RecentlyPlayed, Platforms, RecentlyAdded), hidden.visible)
    assertEquals(
      listOf(RecentlyPlayed, Platforms, Collections, RecentlyAdded),
      hidden.show(Collections).visible,
    )
  }

  @Test
  fun movesAShelfPastItsVisibleNeighbor() {
    val settings = HomeSettings()
    assertEquals(
      listOf(RecentlyPlayed, Platforms, RecentlyAdded, Collections),
      settings.moveUp(RecentlyAdded, settings.visible).visible,
    )
    assertEquals(
      listOf(Platforms, RecentlyPlayed, Collections, RecentlyAdded),
      settings.moveDown(RecentlyPlayed, settings.visible).visible,
    )
    // A hidden shelf in between doesn't take a move.
    val hidden = settings.hide(Platforms)
    val skipping = hidden.moveDown(RecentlyPlayed, hidden.visible)
    assertEquals(listOf(Collections, RecentlyPlayed, RecentlyAdded), skipping.visible)
    assertEquals(
      listOf(Collections, Platforms, RecentlyPlayed, RecentlyAdded),
      skipping.show(Platforms).visible,
    )
    // So doesn't one that's off the screen, such as an empty one.
    assertEquals(
      listOf(Collections, Platforms, RecentlyPlayed, RecentlyAdded),
      settings.moveDown(RecentlyPlayed, shown = listOf(RecentlyPlayed, Collections)).visible,
    )
  }

  @Test
  fun movingPastTheEndsDoesNothing() {
    val settings = HomeSettings()
    assertEquals(settings, settings.moveUp(RecentlyPlayed, settings.visible))
    assertEquals(settings, settings.moveDown(RecentlyAdded, settings.visible))
    val hidden = settings.hide(Collections)
    assertEquals(hidden, hidden.moveUp(Collections, hidden.visible))
  }
}
