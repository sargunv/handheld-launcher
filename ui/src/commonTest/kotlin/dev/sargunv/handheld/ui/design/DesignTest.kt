package dev.sargunv.handheld.ui.design

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class DesignTest {
  @Test
  fun aTitleHashesTheSameEverywhere() {
    // 32-bit FNV-1a over code points, so a made cover looks the same on every device and run.
    assertEquals(157553829u, titleHash("Ikaruga"))
    assertEquals(2387473248u, titleHash("Pokémon 🎮"))
  }

  @Test
  fun screensScaleToShowAsMuchAsTheReference() {
    // The Thor's screens at twice the density are the reference.
    assertEquals(1f, designScale(960.dp, 540.dp))
    assertEquals(1f, designScale(620.dp, 540.dp))
    // The Steam Deck and a desktop window scale up to fit the height.
    assertEquals(800f / 540f, designScale(1280.dp, 800.dp))
    // A narrow window scales to its width instead.
    assertEquals(0.9f, designScale(540.dp, 900.dp))
    // A landscape phone stops at the floor and shows less.
    assertEquals(0.8f, designScale(800.dp, 360.dp))
  }
}
