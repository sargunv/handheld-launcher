package dev.sargunv.handheld.data.library

import dev.sargunv.handheld.data.waitFor
import dev.sargunv.handheld.domain.Adoption
import dev.sargunv.handheld.domain.GameKey
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest

class PlayLogTest {
  private val dir = createTempDirectory("play-log-test").toFile()
  private val file = File(dir, "plays.json")

  @AfterTest fun cleanUp() = check(dir.deleteRecursively())

  private var now = Instant.parse("2025-03-01T00:00:00Z")
  private val clock =
    object : Clock {
      override fun now() = now
    }

  @Test
  fun aLocalGamesLastPlayGoesToItsRomUnlessTheRomsIsLater() = runTest {
    val log = PlayLog(file, backgroundScope, clock)
    val local = GameKey.Local("/roms/gba/Homebrew.gba")
    val other = GameKey.Local("/roms/gba/Other.gba")
    val rom = GameKey.Romm(2)
    val otherRom = GameKey.Romm(3)
    log.record(otherRom)
    now = Instant.parse("2025-03-02T00:00:00Z")
    log.record(local)
    log.record(other)
    now = Instant.parse("2025-03-03T00:00:00Z")
    log.record(rom)

    log.adopt(listOf(Adoption(local, rom), Adoption(other, otherRom)))

    val expected: Map<GameKey, Instant> =
      mapOf(
        rom to Instant.parse("2025-03-03T00:00:00Z"),
        otherRom to Instant.parse("2025-03-02T00:00:00Z"),
      )
    assertEquals(expected, log.lastPlayed.value)
    waitFor { while (PlayLog(file, backgroundScope).lastPlayed.value != expected) delay(10) }
  }
}
