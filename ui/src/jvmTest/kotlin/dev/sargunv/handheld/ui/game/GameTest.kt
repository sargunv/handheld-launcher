package dev.sargunv.handheld.ui.game

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.data.Vault
import dev.sargunv.handheld.data.auth.RommCredentials
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.saves.EarlierSave
import dev.sargunv.handheld.data.saves.SaveCopy
import dev.sargunv.handheld.data.saves.StillRunningChoice
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.launch.LaunchChoice
import dev.sargunv.handheld.domain.launch.LaunchRules
import dev.sargunv.handheld.ui.TestServer
import dev.sargunv.handheld.ui.awaitTag
import dev.sargunv.handheld.ui.awaitText
import dev.sargunv.handheld.ui.fakeRomm
import dev.sargunv.handheld.ui.json
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.page
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.platform
import dev.sargunv.handheld.ui.press
import dev.sargunv.handheld.ui.rom
import dev.sargunv.handheld.ui.saves.SaveConflict
import dev.sargunv.handheld.ui.saves.SaveVersion
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CompletableDeferred
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalTestApi::class)
class GameTest {
  private val temp = TemporaryFolder().apply { create() }

  private val storage = temp.newFolder()
  private val gameFile = File(storage, "ROMs/gb/Game 1.gb")

  @AfterTest fun cleanUp() = temp.delete()

  /** A server with one game, Game 1 on the Game Boy, and two saves of it from another device. */
  private val server = fakeRomm { path, _ ->
    json(
      when (path) {
        "platforms" -> "[${platform()}]"
        "roms" -> page(listOf(rom(1, lastPlayed = "2025-01-01")))
        "roms/identifiers" -> "[1]"
        "collections",
        "collections/smart" -> "[]"
        "saves" -> "[$Save, $EarlierSave]"
        else -> return@fakeRomm respondError(HttpStatusCode.NotFound)
      },
    )
  }

  /** Launches with the game on the device, and opens its page from Home's lower screen. */
  private fun ComposeUiTest.openGame(
    launcher: GameLauncher,
    apps: AppCatalog = AppCatalog.None,
    romHeaders: RomHeaders = RomHeaders.None,
  ) {
    launchHome(launcher, apps, romHeaders)
    awaitTag("touch:game")
    onNodeWithTag("touch:game").performSemanticsAction(SemanticsActions.OnClick)
    awaitTag("primary")
    awaitText("Play")
  }

  /** Launches with the game on the device, on Home. */
  private fun ComposeUiTest.launchHome(
    launcher: GameLauncher,
    apps: AppCatalog = AppCatalog.None,
    romHeaders: RomHeaders = RomHeaders.None,
  ) {
    gameFile.parentFile.mkdirs()
    gameFile.writeText("game")
    launchApp(
      temp,
      server,
      credentials = Vault.InMemory(RommCredentials(TestServer, "rmm_token", 1, "player", "thor")),
      storage = listOf(StorageTarget(storage.path, "Test storage")),
      launcher = launcher,
      apps = apps,
      romHeaders = romHeaders,
    )
    awaitTag("RecentlyPlayed:1")
    // Home knows the game is on the device once its folder has been read.
    waitUntil(timeoutMillis = 5_000) {
      onAllNodes(hasTestTag("RecentlyPlayed:1") and hasContentDescription("on this device", true))
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
  }

  /** Goes from Home to Settings → Open with with the main menu, focusing its first setting. */
  private fun ComposeUiTest.openOpenWithSettings() {
    press(Key.ButtonStart)
    awaitTag("main:Home")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.ButtonA))
    awaitTag("settings:RomM")
    // RomM, then Open with.
    press(Key.DirectionDown)
    awaitTag("settings:openWith:gb")
    press(Key.DirectionRight)
  }

  @Test
  fun playsAGameOnTheDeviceAndSaysHowItWent() = runComposeUiTest {
    val launcher = FakeLauncher()
    openGame(launcher)
    onNodeWithTag("primary").assertIsFocused()

    press(Key.ButtonA)
    awaitText("Played")
    assertEquals(listOf(gameFile.path), launcher.played)
    onNodeWithTag("primary").assertIsFocused()
  }

  @Test
  fun playOnTheLowerScreenPlaysTheGameOnItsPage() = runComposeUiTest {
    val launcher = FakeLauncher()
    openGame(launcher)
    awaitTag("touch:play")
    onNodeWithTag("touch:play").performSemanticsAction(SemanticsActions.OnClick)
    awaitText("Played")
    assertEquals(listOf(gameFile.path), launcher.played)
  }

  @Test
  fun confirmOnAGameOnTheDeviceOpensItsPageWithoutPlaying() = runComposeUiTest {
    val launcher = FakeLauncher()
    launchHome(launcher)
    onNodeWithTag("hint:Confirm").assertTextEquals("A", "Open")
    press(Key.ButtonA)
    awaitTag("primary")
    awaitText("Play")
    onNodeWithTag("primary").assertIsFocused()
    assertTrue(launcher.played.isEmpty())
    // The page's primary action plays it.
    press(Key.ButtonA)
    awaitText("Played")
    assertEquals(listOf(gameFile.path), launcher.played)
  }

  @Test
  fun backWhileALaunchIsUnderWayAsksFirst() = runComposeUiTest {
    val hold = CompletableDeferred<Unit>()
    val launcher = FakeLauncher(hold = hold)
    openGame(launcher)
    press(Key.ButtonA)
    awaitText("Downloading core 40%")
    // The menu waits for the launch, since what it opens would leave the screen.
    onNodeWithTag("hint:Menu").assertDoesNotExist()
    press(Key.ButtonB)
    // Staying has focus first, so one press too many keeps the launch going.
    onNodeWithTag("leave:cancel").assertIsFocused()
    press(Key.ButtonA)
    onNodeWithTag("leave:cancel").assertDoesNotExist()
    assertFalse(launcher.canceled)
    onNodeWithText("Downloading core 40%").assertExists()
    // Leaving stops the launch.
    press(Key.ButtonB)
    press(listOf(Key.DirectionRight, Key.ButtonA))
    awaitTag("RecentlyPlayed:1")
    assertTrue(launcher.canceled)
    assertTrue(launcher.played.isEmpty())
  }

  @Test
  fun aLaunchThatFinishesClosesTheQuestion() = runComposeUiTest {
    val hold = CompletableDeferred<Unit>()
    val launcher = FakeLauncher(hold = hold)
    openGame(launcher)
    press(Key.ButtonA)
    awaitText("Downloading core 40%")
    press(Key.ButtonB)
    onNodeWithTag("leave:cancel").assertIsFocused()
    hold.complete(Unit)
    awaitText("Played")
    onNodeWithTag("leave:cancel").assertDoesNotExist()
    onNodeWithTag("primary").assertIsFocused()
  }

  @Test
  fun asksWhichSaveToKeepBeforeAGameStarts() = runComposeUiTest {
    val now = Clock.System.now()
    val conflict =
      SaveConflict("Game 1", SaveVersion(now - 1.hours, 8192), SaveVersion(now - 2.hours, 8192))
    val launcher = FakeLauncher(conflict)
    openGame(launcher)

    press(Key.ButtonA)
    awaitText("Choose a save")
    // The newer copy, this device's, has focus.
    onNodeWithTag(SaveCopy.Device.name).assertIsFocused()
    press(Key.ButtonA)
    awaitText("Played")
    assertEquals(SaveCopy.Device, launcher.chosen)
    assertEquals(listOf(gameFile.path), launcher.played)
  }

  @Test
  fun backAtTheSaveChoiceCancelsTheLaunch() = runComposeUiTest {
    val now = Clock.System.now()
    val conflict =
      SaveConflict("Game 1", SaveVersion(now - 1.hours, 8192), SaveVersion(now - 2.hours, 8192))
    val launcher = FakeLauncher(conflict)
    openGame(launcher)

    press(Key.ButtonA)
    awaitText("Choose a save")
    press(Key.ButtonB)
    awaitTag("primary")
    onNodeWithTag("primary").assertIsFocused()
    assertTrue(launcher.played.isEmpty())
  }

  @Test
  fun asksBeforePullingWhileTheEmulatorMayStillBeRunning() = runComposeUiTest {
    val launcher = FakeLauncher(stillRunning = "ARMSX2")
    openGame(launcher)

    press(Key.ButtonA)
    awaitText("ARMSX2 may still be running")
    // Closing isn't offered when the setting is off.
    onNodeWithTag("stillRunning:quitFirst").assertIsFocused()
    onNodeWithTag("stillRunning:closeNow").assertDoesNotExist()
    press(Key.ButtonA)
    awaitTag("primary")
    assertEquals(StillRunningChoice.QuitFirst, launcher.stillRunningChoice)
    assertTrue(launcher.played.isEmpty(), "Quitting first cancels the launch")

    press(Key.ButtonA)
    awaitText("ARMSX2 may still be running")
    press(listOf(Key.DirectionDown, Key.ButtonA))
    awaitText("Played")
    assertEquals(StillRunningChoice.PlayDeviceSave, launcher.stillRunningChoice)
    assertEquals(listOf(gameFile.path), launcher.played)

    // Back cancels, like quitting first.
    press(Key.ButtonA)
    awaitText("ARMSX2 may still be running")
    press(Key.ButtonB)
    awaitTag("primary")
    assertEquals(StillRunningChoice.QuitFirst, launcher.stillRunningChoice)
    assertEquals(listOf(false, false, false), launcher.closeEmulators)
  }

  @Test
  fun offersToCloseTheEmulatorWhenTheSettingIsOn() = runComposeUiTest {
    val launcher = FakeLauncher(stillRunning = "ARMSX2", canCloseEmulators = true)
    openGame(launcher)

    // The setting, in Settings → Open with, is off by default, and turning it on explains it first.
    press(Key.ButtonB)
    awaitTag("RecentlyPlayed:1")
    openOpenWithSettings()
    onNodeWithTag("settings:closeEmulators").assertIsFocused()
    onNodeWithTag("settings:closeEmulators").assertIsOff()
    press(Key.ButtonA)
    awaitTag("closeEmulators:cancel")
    // Cancel has focus first, so one press too many leaves it off.
    onNodeWithTag("closeEmulators:cancel").assertIsFocused()
    press(listOf(Key.DirectionRight, Key.ButtonA))
    onNodeWithTag("settings:closeEmulators").assertIsOn()
    press(Key.ButtonB)

    // The game's page plays it.
    awaitTag("RecentlyPlayed:1")
    press(Key.ButtonA)
    awaitTag("primary")
    press(Key.ButtonA)
    awaitText("ARMSX2 may still be running")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.ButtonA))
    awaitText("Played")
    assertEquals(StillRunningChoice.CloseNow, launcher.stillRunningChoice)
    assertEquals(listOf(true), launcher.closeEmulators)
  }

  @Test
  fun theCloseEmulatorsSettingShowsOnlyWhereTheDeviceCanClose() = runComposeUiTest {
    openGame(FakeLauncher())
    press(Key.ButtonB)
    awaitTag("RecentlyPlayed:1")
    openOpenWithSettings()
    onNodeWithTag("settings:closeEmulators").assertDoesNotExist()
  }

  @Test
  fun removesTheGameFromTheMenuAfterAsking() = runComposeUiTest {
    openGame(FakeLauncher())

    press(Key.ButtonX)
    onNodeWithTag("menu:open-with").assertIsFocused()
    press(listOf(Key.DirectionDown, Key.ButtonA))
    awaitText("Remove Game 1?")
    // Cancel has focus first, so one press too many removes nothing.
    onNodeWithTag("remove:cancel").assertIsFocused()
    press(Key.ButtonA)
    assertTrue(gameFile.exists())

    press(listOf(Key.ButtonX, Key.DirectionDown, Key.ButtonA, Key.DirectionRight, Key.ButtonA))
    awaitText("Download")
    onNode(hasTestTag("primary") and hasText("1 KiB")).assertExists()
    assertFalse(gameFile.exists())
    onNodeWithTag("primary").assertIsFocused()
  }

  @Test
  fun opensTheGameWithTheAppChosenForIt() = runComposeUiTest {
    val launcher = FakeLauncher()
    val apps = AppCatalog {
      listOf(InstalledApp("com.example.notes", "Notes"), InstalledApp("com.retroarch", "RetroArch"))
    }
    openGame(launcher, apps)

    press(listOf(Key.ButtonX, Key.ButtonA))
    awaitText("Open Game 1 with")
    // The built-in session comes first, with the platform's core, and is the platform's default.
    // The known emulator follows, with the same core.
    onNodeWithTag("app:builtin:null").assertIsFocused()
    onNode(hasTestTag("app:builtin:null") and hasText("Built-in, Gambatte")).assertExists()
    onNode(hasTestTag("app:builtin:null") and hasText("Game Boy default")).assertExists()
    onNodeWithTag("app:com.retroarch:gambatte_libretro").assertExists()
    // The lower screen names where the game opens, and the rule that decides it.
    awaitText("Opens in Built-in, Gambatte")
    onNodeWithTag("openWith:rule").assertTextEquals("Game Boy default")

    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.ButtonA))
    awaitText("Play")
    press(Key.ButtonA)
    awaitText("Played")
    assertEquals(
      listOf(
        LaunchRules(
          gameOverrides = mapOf(GameKey.Romm(1) to LaunchChoice.App("com.example.notes")),
        ),
      ),
      launcher.rules,
    )

    // Back on Open with, the game's choice is current, and clearing it goes back to the default.
    press(listOf(Key.ButtonX, Key.ButtonA))
    awaitText("Opens in Notes")
    onNodeWithTag("openWith:rule").assertTextEquals("Chosen for this game")
    onNodeWithTag("openWith:current").assert(hasText("Notes"))
    onNodeWithTag("openWith:cleared").assert(hasText("Built-in, Gambatte"))
    press(listOf(Key.DirectionRight, Key.ButtonA))
    awaitText("Play")
    press(Key.ButtonA)
    waitUntil(timeoutMillis = 5_000) { launcher.rules.size == 2 }
    assertEquals(LaunchRules(), launcher.rules.last())
  }

  @Test
  fun thePageSaysWhereTheSavesStand() = runComposeUiTest {
    openGame(FakeLauncher())
    onNodeWithTag("game:saves:line").assertTextEquals("Save on RomM", "From Steam Deck")
    // RomM's emulator tag is machinery, and with one emulator there's nothing to tell apart.
    onNodeWithText("mgba", substring = true).assertDoesNotExist()
  }

  @Test
  fun restoresAnEarlierSaveFromTheSaveHistory() = runComposeUiTest {
    val launcher = FakeLauncher()
    openGame(launcher)
    press(Key.ButtonX)
    awaitTag("menu:save-history")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.ButtonA))
    // The current save isn't an earlier one.
    awaitTag("save:romm:4")
    onNodeWithTag("save:romm:5").assertDoesNotExist()
    onNode(hasTestTag("save:romm:4") and hasText("Steam Deck") and hasText("3 days ago"))
      .assertExists()

    press(Key.ButtonA)
    awaitText("Restore this save?")
    onNodeWithText("Saved on Steam Deck, 3 days ago").assertExists()
    // Cancel has the focus first.
    press(listOf(Key.DirectionRight, Key.ButtonA))
    awaitText("Restored\nSaved on Steam Deck, 3 days ago")
    assertEquals(4L, (launcher.restored.single() as EarlierSave.OnRomm).save.id)
  }

  @Test
  fun detailsShowTheFileItsHeaderAndTheRulesThatDecideWhereItOpens() = runComposeUiTest {
    val read = mutableListOf<String>()
    val headers = RomHeaders { _, path ->
      read += path
      listOf(
        RomHeaderField(RomHeaderField.Key.TITLE, RomHeaderField.Value.Text("TIC-TAC-TOE")),
        RomHeaderField(RomHeaderField.Key.ROM_SIZE, RomHeaderField.Value.Size(32768)),
      )
    }
    openGame(FakeLauncher(), romHeaders = headers)
    // The page itself shows none of it.
    onNodeWithText("TIC-TAC-TOE").assertDoesNotExist()

    press(Key.ButtonX)
    awaitTag("menu:details")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.ButtonA))
    awaitTag("details:header")
    onNode(hasText("Title") and hasText("TIC-TAC-TOE")).assertExists()
    onNode(hasText("ROM") and hasText("32 KiB")).assertExists()
    onNodeWithTag("details:path").assert(hasText("ROMs/gb/Game 1.gb"))
    onNodeWithTag("details:volume").assert(hasText("Test storage"))
    onNodeWithText("Platform Game Boy: Built-in, Gambatte (default)").assertExists()
    assertEquals(listOf(gameFile.path), read.distinct())
  }

  @Test
  fun thePageListsTheAchievementsAndWhichAreUnlocked() = runComposeUiTest {
    val achievements =
      """"ra_id": 9, "merged_ra_metadata": {"achievements": [
      {"ra_id": 1, "title": "First steps", "points": 5},
      {"ra_id": 2, "title": "All clear", "description": "Clear every puzzle", "points": 25}]},"""
    val withSet = rom(1).replace("\"url_cover\": \"\",", "\"url_cover\": \"\", $achievements")
    val server = fakeRomm { path, _ ->
      json(
        when (path) {
          "platforms" -> "[${platform()}]"
          "roms" -> page(listOf(withSet))
          "roms/identifiers" -> "[1]"
          "roms/1" -> withSet
          "users/me" ->
            """{"id": 1, "username": "player", "ra_username": "player", "ra_progression":
            {"results": [{"rom_ra_id": 9, "earned_achievements": [{"id": "1"}]}]}}"""
          "collections",
          "collections/smart" -> "[]"
          "saves" -> "[]"
          else -> return@fakeRomm respondError(HttpStatusCode.NotFound)
        },
      )
    }
    launchApp(temp, server, open = OpenTarget.Game(1))
    awaitText("1 of 2 unlocked")
    onNode(hasText("First steps") and hasText("Unlocked")).assertExists()
    onNode(hasText("All clear") and hasText("Clear every puzzle") and hasText("Locked"))
      .assertExists()
  }

  private companion object {
    val Save: String
      get() {
        val yesterday = Clock.System.now() - 25.hours
        return """{"id": 5, "rom_id": 1, "file_name": "Game 1.sav", "file_size_bytes": 8192,
        "emulator": "mgba", "slot": "autosave", "download_path": "/api/saves/5/content",
        "origin_device_id": "deck", "device_syncs": [{"device_id": "deck",
        "device_name": "Steam Deck", "last_synced_at": "$yesterday"}],
        "created_at": "$yesterday", "updated_at": "$yesterday"}"""
      }

    val EarlierSave: String
      get() {
        val earlier = Clock.System.now() - 73.hours
        return """{"id": 4, "rom_id": 1, "file_name": "Game 1.sav", "file_size_bytes": 8192,
        "emulator": "mgba", "slot": "autosave", "download_path": "/api/saves/4/content",
        "origin_device_id": "deck", "device_syncs": [{"device_id": "deck",
        "device_name": "Steam Deck", "last_synced_at": "$earlier"}],
        "created_at": "$earlier", "updated_at": "$earlier"}"""
      }
  }
}
