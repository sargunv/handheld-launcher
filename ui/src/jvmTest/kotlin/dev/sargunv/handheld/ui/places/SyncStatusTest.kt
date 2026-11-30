package dev.sargunv.handheld.ui.places

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.data.romm.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class SyncStatusTest {
  @Test
  fun howLongAgoMovesOnEachMinute() = runComposeUiTest {
    val synced = Instant.parse("2025-03-01T12:00:00Z")
    var time = synced
    val clock =
      object : Clock {
        override fun now() = time
      }
    var shown: String? = null
    setContent { shown = shownStatus(SyncStatus.Synced, synced, rememberNow(clock, synced)) }
    waitForIdle()
    assertEquals("Synced just now", shown)
    time += 3.minutes
    mainClock.advanceTimeBy(1.minutes.inWholeMilliseconds)
    assertEquals("Synced 3 minutes ago", shown)
  }
}
