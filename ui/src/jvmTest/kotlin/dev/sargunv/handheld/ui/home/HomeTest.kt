package dev.sargunv.handheld.ui.home

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.settings.HomeSettings
import dev.sargunv.handheld.data.settings.HomeShelf
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.ui.assertFocused
import dev.sargunv.handheld.ui.awaitFocused
import dev.sargunv.handheld.ui.awaitTag
import dev.sargunv.handheld.ui.awaitText
import dev.sargunv.handheld.ui.collection
import dev.sargunv.handheld.ui.dualscreen.DualScreenLayout
import dev.sargunv.handheld.ui.fakeRomm
import dev.sargunv.handheld.ui.game.FakeLauncher
import dev.sargunv.handheld.ui.game.GameLauncher
import dev.sargunv.handheld.ui.json
import dev.sargunv.handheld.ui.lastPlayed
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.page
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.platform
import dev.sargunv.handheld.ui.press
import dev.sargunv.handheld.ui.rom
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalTestApi::class)
class HomeTest {
  private val temp = TemporaryFolder().apply { create() }

  /** The presses of the system's HOME, which [pressHome] makes. */
  private val homePresses = Channel<Unit>(Channel.UNLIMITED)

  private val storage = temp.newFolder()

  @AfterTest fun cleanUp() = temp.delete()

  /**
   * A server with three games on one platform. The user played game 2 last and game 1 before it,
   * and game 3 was added most recently. One collection holds games 1 and 2.
   */
  /** The games the server says were played, the latest first. */
  private var playedGames = listOf(2, 1)

  /** Holds the server's answers until it completes, so the first sync waits. */
  private val held = CompletableDeferred<Unit>().apply { complete(Unit) }

  private fun server(
    fail: Boolean = false,
    played: Boolean = true,
    hold: CompletableDeferred<Unit> = held,
  ) = fakeRomm { path, request ->
    hold.await()
    if (fail) return@fakeRomm respondError(HttpStatusCode.InternalServerError)
    val games = (1..3).map { id -> rom(id, added = "2024-01-0$id", lastPlayed = lastPlayed(id)) }
    json(
      when (path) {
        "platforms" -> "[${platform(roms = 3)}]"
        "roms" ->
          if (request.lastPlayed) {
            page(if (played) playedGames.map { games[it - 1] } else emptyList())
          } else {
            page(games)
          }
        "roms/identifiers" -> "[1, 2, 3]"
        "collections" -> "[${collection(1, "Favourites", listOf(1, 2))}]"
        "collections/smart" -> "[]"
        else -> return@fakeRomm respondError(HttpStatusCode.NotFound)
      },
    )
  }

  /** When the server says game [id] was last played: later the earlier it is in [playedGames]. */
  private fun lastPlayed(id: Int): String? =
    playedGames.indexOf(id).takeIf { it >= 0 }?.let { "2025-0${9 - it}-01" }

  private fun ComposeUiTest.launch(
    fail: Boolean = false,
    played: Boolean = true,
    settings: Settings = Settings(),
    storage: List<StorageTarget> = emptyList(),
    launcher: GameLauncher = GameLauncher.Unsupported,
    hold: CompletableDeferred<Unit> = held,
    clock: Clock = Clock.System,
  ) =
    launchApp(
      temp,
      server(fail, played, hold),
      storage = storage,
      settings = settings,
      launcher = launcher,
      homePresses = homePresses.receiveAsFlow(),
      layout = DualScreenLayout.Separate,
      clock = clock,
    )

  private fun ComposeUiTest.pressHome() {
    homePresses.trySend(Unit)
    waitForIdle()
  }

  /** Goes to [place] from Home with R2, as the player would. */
  private fun ComposeUiTest.goFromHome(place: Place) {
    press(List(place.ordinal) { Key.ButtonR2 })
    awaitTag("place:${place.name}")
  }

  @Test
  fun coversHeadersAndHintsDescribeThemselvesToAccessibilityServices() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    // A cover is one button, which says the game's title once and whether it's on the device.
    onNodeWithTag("RecentlyPlayed:2")
      .assertContentDescriptionEquals("Game 2, not on this device")
      .assert(expectValue(SemanticsProperties.Role, Role.Button))
      .assertHasClickAction()
    onAllNodesWithText("Game 2").assertCountEquals(0)
    onNodeWithText("Recently played").assert(isHeading())
    onNodeWithTag("place:Home").assert(isHeading()).assertTextEquals("Home")
    // Each hint is one element: the button, then what it does.
    onNodeWithTag("hint:Confirm").assertTextEquals("A", "Open")
  }

  @Test
  fun aScreenReaderPicksAPlaceFromTheTabs() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    onNodeWithTag("places:tab:Home").assertIsSelected()
    onNodeWithTag("places:tab:Downloads").assertIsNotSelected()
    onNodeWithTag("places:tab:Downloads").performSemanticsAction(SemanticsActions.OnClick)
    awaitTag("place:Downloads")
    onNodeWithText("Queue empty").assertExists()
    onNodeWithTag("places:tab:Downloads").assertIsSelected()
  }

  @Test
  fun aScreenReaderCantPressWhatsBehindAMenu() = runComposeUiTest {
    launch()
    awaitFocused("RecentlyPlayed:2")
    press(Key.ButtonX)
    awaitTag("menu:open-with")
    onNodeWithTag("menu:open-with").assertHasClickAction()
    onNodeWithTag("RecentlyPlayed:2").assertIsNotEnabled()
    onNodeWithTag("places:tab:Settings").assertHasNoClickAction()
  }

  @Test
  fun aLongPressFocusesACoverAndOpensItsMenu() = runComposeUiTest {
    launch()
    awaitFocused("RecentlyPlayed:2")
    onNodeWithTag("RecentlyPlayed:1").performTouchInput { longClick() }
    awaitTag("menu:open-with")
    // The menu is the pressed game's, not the one focused before.
    waitForIdle()
    onAllNodes(hasText("Game 2") and isHeading()).assertCountEquals(0)
    onNode(hasText("Game 1") and isHeading()).assertExists()
    press(Key.ButtonB)
    awaitFocused("RecentlyPlayed:1")
  }

  @Test
  fun tappingAHintSendsItsAction() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.ButtonA))
    awaitFocused("game:1")
    onNodeWithTag("hint:Back").performClick()
    onNodeWithTag("place:Home").assertExists()
    awaitFocused("collection:Regular:1")
  }

  @Test
  fun focusesTheLastPlayedGameFirst() = runComposeUiTest {
    launch()
    // Focus lands once the shelf has laid out its covers.
    awaitFocused("RecentlyPlayed:2")
    press(Key.DirectionRight)
    assertFocused("RecentlyPlayed:1")
    press(Key.DirectionDown)
    assertFocused("platform:1")
    press(Key.DirectionDown)
    assertFocused("collection:Regular:1")
    press(Key.DirectionDown)
    // The newest game comes first.
    assertFocused("RecentlyAdded:3")
  }

  @Test
  fun l2AndR2SwitchPlacesAndBackComesHome() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionRight))
    assertFocused("RecentlyAdded:2")
    // L2 stops at Home, and R2 stops at Settings.
    press(Key.ButtonL2)
    assertFocused("RecentlyAdded:2")
    press(List(4) { Key.ButtonR2 })
    awaitTag("place:Settings")
    press(List(2) { Key.ButtonL2 })
    awaitTag("library:platform:1")
    onNodeWithTag("places:tab:Library").assertIsSelected()
    assertFocused("library:platform:1")
    // L and R switch the Library's tabs, not places.
    press(Key.ButtonR1)
    onNodeWithTag("place:Library").assertExists()
    onNodeWithTag("library:tab:Collections").assertIsSelected()
    // Back goes Home, with focus where it was.
    press(Key.ButtonB)
    onNodeWithTag("place:Home").assertExists()
    assertFocused("RecentlyAdded:2")
    // On Home, Back does nothing.
    press(Key.ButtonB)
    onNodeWithTag("place:Home").assertExists()
    assertFocused("RecentlyAdded:2")
  }

  @Test
  fun startGoesHomeFromInsideAPlace() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    goFromHome(Place.Library)
    press(Key.ButtonA)
    awaitTag("shelf:platform:1")
    press(Key.ButtonStart)
    onNodeWithTag("place:Home").assertExists()
    awaitFocused("RecentlyPlayed:2")
  }

  @Test
  fun aGameOpensItsScreenAndBackComesHome() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    // The game being played isn't on the device, so Confirm opens its page rather than playing.
    onNodeWithTag("hint:Confirm").assertTextEquals("A", "Open")
    press(Key.ButtonA)
    // The primary action has focus first.
    awaitTag("primary")
    assertFocused("primary")
    onNode(hasTestTag("primary") and hasText("Download") and hasText("1 KiB")).assertExists()
    press(Key.ButtonB)
    assertFocused("RecentlyPlayed:2")
  }

  @Test
  fun aCollectionOpensItsGamesAndBackComesHome() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    press(listOf(Key.DirectionDown, Key.DirectionDown))
    assertFocused("collection:Regular:1")
    onNodeWithTag("collection:Regular:1")
      .assertContentDescriptionEquals("Favourites, 2 games")
      .assertHasClickAction()
    onNodeWithTag("hint:Confirm").assertTextEquals("A", "Open")
    press(Key.ButtonA)
    awaitTag("shelf:collection:Regular:1")
    onNodeWithTag("place:Library").assertExists()
    awaitFocused("game:1")
    onNodeWithTag("game:3").assertDoesNotExist()
    onNodeWithTag("hint:Back").assertTextEquals("B", "Home")
    press(Key.ButtonB)
    onNodeWithTag("place:Home").assertExists()
    awaitFocused("collection:Regular:1")
    // The Library shows the collection's tab, with it focused.
    goFromHome(Place.Library)
    onNodeWithTag("library:tab:Collections").assertIsSelected()
    awaitFocused("library:collection:Regular:1")
  }

  @Test
  fun homeStartsOverOnHomeWithFocusOnItsFirstItem() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionRight))
    assertFocused("RecentlyAdded:2")
    pressHome()
    awaitFocused("RecentlyPlayed:2")
    goFromHome(Place.Library)
    awaitTag("library:platform:1")
    pressHome()
    onNodeWithTag("place:Home").assertExists()
    awaitFocused("RecentlyPlayed:2")
  }

  @Test
  fun homeLeavesAGameForHome() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    press(listOf(Key.DirectionRight, Key.ButtonA))
    awaitTag("primary")
    pressHome()
    awaitFocused("RecentlyPlayed:2")
    onNodeWithTag("primary").assertDoesNotExist()
  }

  @Test
  fun homeDuringAPlayLeavesItsScreenAlone() = runComposeUiTest {
    File(storage, "ROMs/gb/Game 2.gb").apply {
      parentFile.mkdirs()
      writeText("game")
    }
    val hold = CompletableDeferred<Unit>()
    val launcher = FakeLauncher(hold = hold)
    launch(storage = listOf(StorageTarget(storage.path, "Test storage")), launcher = launcher)
    awaitTag("RecentlyPlayed:2")
    waitUntil(timeoutMillis = 5_000) {
      onAllNodes(hasTestTag("RecentlyPlayed:2") and hasContentDescription("on this device", true))
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    press(Key.ButtonA)
    awaitTag("primary")
    press(Key.ButtonA)
    runBlocking { launcher.started.await() }
    pressHome()
    onNodeWithTag("primary").assertExists()
    hold.complete(Unit)
    awaitText("Played")
  }

  @Test
  fun homeClosesAnOpenDialogFirst() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    goFromHome(Place.Library)
    awaitFocused("library:platform:1")
    press(Key.ButtonX)
    awaitTag("menu:open-with")
    pressHome()
    onNodeWithTag("menu:open-with").assertDoesNotExist()
    onNodeWithTag("place:Library").assertExists()
    assertFocused("library:platform:1")
    // The next press goes Home.
    pressHome()
    onNodeWithTag("place:Home").assertExists()
    awaitFocused("RecentlyPlayed:2")
  }

  @Test
  fun aDialogOpenedAfterHomeStaysOpen() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    pressHome()
    press(Key.ButtonX)
    awaitTag("menu:open-with")
    waitForIdle()
    onNodeWithTag("menu:open-with").assertExists()
  }

  @Test
  fun aGameQueuesAndDownloadsOpensAndCancelsIt() = runComposeUiTest {
    launch()
    awaitTag("RecentlyPlayed:2")
    press(Key.ButtonA)
    awaitTag("primary")
    // Download is the primary action, so the menu doesn't repeat it.
    press(Key.ButtonX)
    assertFocused("menu:open-with")
    onNodeWithTag("menu:download").assertDoesNotExist()
    press(Key.ButtonB)
    assertFocused("primary")
    press(listOf(Key.ButtonA, Key.ButtonB))
    // The places' tabs count the queue.
    waitUntil(timeoutMillis = 5_000) {
      onAllNodes(
          hasTestTag("places:tab:Downloads") and hasContentDescription("Downloads, 1 in the queue"),
        )
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    press(List(2) { Key.ButtonR2 })
    awaitTag("download:2")
    // The test server doesn't serve the game, so the download fails and waits for a retry.
    awaitText("Download failed\nNot found")
    // Confirm opens the game's page.
    onNodeWithTag("hint:Confirm").assertTextEquals("A", "Open")
    press(Key.ButtonA)
    awaitTag("primary")
    onNodeWithText("Game 2").assert(isHeading())
    press(Key.ButtonB)
    awaitFocused("download:2")
    press(Key.ButtonX)
    assertFocused("menu:retry")
    press(listOf(Key.DirectionDown, Key.ButtonA))
    awaitText("Queue empty")
  }

  @Test
  fun aSyncThatLandsLeavesFocusWhereItIs() = runComposeUiTest {
    val data = launch()
    assertFocused("RecentlyPlayed:2")
    // Game 3 is played elsewhere, so it comes first, and game 2 moves along the shelf.
    playedGames = listOf(3, 2, 1)
    data.romm.syncNow()
    awaitTag("RecentlyPlayed:3")
    assertFocused("RecentlyPlayed:2")
    // When the focused game leaves its shelf, focus stays on the shelf.
    press(Key.DirectionRight)
    assertFocused("RecentlyPlayed:1")
    playedGames = listOf(3, 2)
    data.romm.syncNow()
    waitUntil(timeoutMillis = 5_000) {
      onAllNodes(hasTestTag("RecentlyPlayed:1")).fetchSemanticsNodes().isEmpty()
    }
    awaitFocused("RecentlyPlayed:3")
  }

  @Test
  fun placeholdersShowUntilTheFirstSyncThenTheLastGamePlayedHasFocus() = runComposeUiTest {
    val hold = CompletableDeferred<Unit>()
    launch(hold = hold)
    awaitTag("home:placeholders")
    onNodeWithText("Recently played").assertExists()
    hold.complete(Unit)
    assertFocused("RecentlyPlayed:2")
    onNodeWithTag("home:placeholders").assertDoesNotExist()
  }

  @Test
  fun xOpensTheFocusedItemsMenu() = runComposeUiTest {
    launch()
    assertFocused("RecentlyPlayed:2")
    onNodeWithTag("hint:Menu").assertTextEquals("X", "Menu")
    // A game's is its page's menu.
    press(Key.ButtonX)
    assertFocused("menu:open-with")
    press(Key.ButtonB)
    assertFocused("RecentlyPlayed:2")
    // A platform's chooses the app its games open in.
    press(listOf(Key.DirectionDown, Key.ButtonX))
    assertFocused("menu:open-with")
    press(Key.ButtonA)
    awaitText("Open Game Boy games with")
  }

  @Test
  fun theOptionsTurnAShelfOffAndOnAgain() = runComposeUiTest {
    val settings = launch().settings.settings
    assertFocused("RecentlyPlayed:2")
    onNodeWithTag("hint:Options").assertTextEquals("Select", "Options")
    press(Key.ButtonSelect)
    assertFocused("options:RecentlyPlayed")
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.ButtonA))
    onNodeWithTag("shelf:Collections").assertDoesNotExist()
    assertEquals(setOf(HomeShelf.Collections), settings.value.home.hidden)
    press(Key.ButtonA)
    waitUntil(timeoutMillis = 5_000) { settings.value.home == HomeSettings() }
  }

  @Test
  fun theOptionsMoveAShelf() = runComposeUiTest {
    val settings = launch().settings.settings
    assertFocused("RecentlyPlayed:2")
    press(Key.ButtonSelect)
    assertFocused("options:RecentlyPlayed")
    // The first shelf can only move down.
    press(listOf(Key.DirectionRight, Key.DirectionRight))
    assertFocused("options:down:RecentlyPlayed")
    press(Key.ButtonA)
    assertEquals(
      listOf(
        HomeShelf.Platforms,
        HomeShelf.RecentlyPlayed,
        HomeShelf.Collections,
        HomeShelf.RecentlyAdded,
      ),
      settings.value.home.visible,
    )
    // Focus moves with the shelf.
    assertFocused("options:down:RecentlyPlayed")
    press(Key.ButtonB)
    assertFocused("RecentlyPlayed:2")
  }

  @Test
  fun everyShelfOffSaysSo() = runComposeUiTest {
    val off = HomeShelf.entries.fold(HomeSettings()) { home, shelf -> home.hide(shelf) }
    launch(settings = Settings(home = off))
    awaitText("All shelves off")
    press(Key.ButtonSelect)
    assertFocused("options:RecentlyPlayed")
  }

  @Test
  fun saysHowLongAgoTheLibrarySynced() = runComposeUiTest {
    val now = Instant.parse("2025-03-01T12:00:00Z")
    launch(
      clock =
        object : Clock {
          override fun now() = now
        },
    )
    awaitText("Synced just now")
  }

  @Test
  fun saysSoWhenTheFirstSyncFails() = runComposeUiTest {
    launch(fail = true)
    waitUntil(timeoutMillis = 5_000) {
      onAllNodes(hasText("Offline") and !hasTestTag("sync:status"))
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
  }
}
