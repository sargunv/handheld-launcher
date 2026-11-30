package dev.sargunv.handheld.ui.game

import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.romm.RommSave
import dev.sargunv.handheld.data.saves.EarlierSave
import dev.sargunv.handheld.data.saves.SaveHistory
import dev.sargunv.handheld.data.saves.SaveOrigin
import dev.sargunv.handheld.data.saves.SaveState
import dev.sargunv.handheld.data.saves.SaveStatus
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.saves.NO_SAVE_HERE
import dev.sargunv.handheld.ui.saves.NO_SAVE_YET
import dev.sargunv.handheld.ui.saves.SaveLine
import dev.sargunv.handheld.ui.saves.saveStatusLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class GameModelTest {
  private val rom =
    Rom(
      id = 1,
      platformId = 1,
      platformSlug = PlatformSlug("gba"),
      title = "Game",
      sortKey = "game",
      fileName = "Game.gba",
      sizeBytes = 4_200_000,
      summary = null,
      genres = emptyList(),
      releaseDate = null,
      coverSmallUrl = null,
      coverLargeUrl = null,
      files = emptyList(),
      addedAt = Instant.fromEpochSeconds(0),
    )

  @Test
  fun thePrimaryActionFollowsTheGamesState() {
    assertNull(primaryAction(rom, null, playing = false))
    val download = primaryAction(rom, RomStatus.NotOnDevice, playing = false)
    assertEquals("Download", download?.label)
    assertEquals("4 MiB", download?.detail)
    assertEquals(
      PrimaryAction.Waiting("Downloading", "40%", showsProgress = true, progress = 0.4f),
      primaryAction(rom, RomStatus.Downloading(1_680_000, 4_200_000), playing = false),
    )
    assertEquals(PrimaryAction.Retry, primaryAction(rom, RomStatus.Failed("x"), playing = false))
    assertEquals(
      PrimaryAction.Play("/ROMs/gba/Game.gba"),
      primaryAction(rom, RomStatus.OnDevice("/ROMs/gba/Game.gba"), playing = false),
    )
    assertEquals(
      PrimaryAction.Waiting("Playing"),
      primaryAction(rom, RomStatus.OnDevice("/ROMs/gba/Game.gba"), playing = true),
    )
    assertEquals(
      PrimaryAction.Waiting("Downloading core 40%"),
      primaryAction(
        rom,
        RomStatus.OnDevice("/ROMs/gba/Game.gba"),
        playing = true,
        progress = "Downloading core 40%",
      ),
    )
  }

  @Test
  fun theSavesSayWhereEachAppsSaveStandsByAppOnlyWhenThereAreSeveral() {
    val now = Instant.parse("2025-01-10T12:00:00Z")
    val builtIn =
      SaveStatus(
        emulator = "builtin-mgba_libretro",
        state = SaveState.Synced,
        checkedAt = now - 2.hours,
        syncedAt = now - 2.hours,
        origin = SaveOrigin.OtherDevice("Steam Deck"),
      )
    // RomM doesn't name the device with the id "gone", as after a reinstall gives it a new one.
    val pizzaBoy =
      RommSave(
        id = 1,
        fileName = "Game.sav",
        fileSizeBytes = 8192,
        emulator = "pizza_boy_gba_pro",
        originDeviceId = "gone",
        updatedAt = now - 1.days,
      )
    val history = SaveHistory(emptyList(), listOf(EarlierSave.OnRomm(pizzaBoy, null)), null)
    assertEquals(
      listOf(SaveLine("Synced", "Saved on Steam Deck, 2 hours ago")),
      saveStatusLines(listOf(builtIn), null, now),
    )
    assertEquals(
      listOf(
        SaveLine("Synced", "Saved on Steam Deck, 2 hours ago", app = "Built-in"),
        SaveLine("Save on RomM", "From another device", app = "Pizza Boy GBA Pro"),
      ),
      saveStatusLines(listOf(builtIn), history, now),
    )
    assertEquals(
      listOf(SaveLine("Conflict", "Choose at the next play")),
      saveStatusLines(listOf(builtIn.copy(state = SaveState.Conflict)), null, now),
    )
    assertEquals(
      listOf(SaveLine(NO_SAVE_YET)),
      saveStatusLines(emptyList(), SaveHistory(emptyList(), emptyList(), null), now),
    )
    // Out of reach, RomM may have saves the device doesn't know of.
    assertEquals(
      listOf(SaveLine(NO_SAVE_HERE, "RomM out of reach")),
      saveStatusLines(emptyList(), SaveHistory(emptyList(), emptyList(), "Offline"), now),
    )
  }
}
