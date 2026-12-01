package dev.sargunv.handheld.ui.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.settings.GridView
import dev.sargunv.handheld.data.settings.LibraryFilter
import dev.sargunv.handheld.data.settings.LibraryGrid
import dev.sargunv.handheld.data.settings.LibrarySettings
import dev.sargunv.handheld.data.settings.LibrarySort
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.ui.assertFocused
import dev.sargunv.handheld.ui.awaitFocused
import dev.sargunv.handheld.ui.awaitTag
import dev.sargunv.handheld.ui.awaitText
import dev.sargunv.handheld.ui.collection
import dev.sargunv.handheld.ui.fakeRomm
import dev.sargunv.handheld.ui.json
import dev.sargunv.handheld.ui.lastPlayed
import dev.sargunv.handheld.ui.launchApp
import dev.sargunv.handheld.ui.page
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.platform
import dev.sargunv.handheld.ui.press
import dev.sargunv.handheld.ui.rom
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalTestApi::class)
class LibraryTest {
  private val temp = TemporaryFolder().apply { create() }

  @AfterTest fun cleanUp() = temp.delete()

  /**
   * A server with two platforms of games and an empty third. On the Game Boy: Alpha, Bravo and
   * Zulu, with Zulu added first and Bravo last. On the NES: Contra and Metroid, with Metroid added
   * last. With [collections], three collections: Couch holds Bravo and Contra, Solo holds Alpha,
   * and Zero holds nothing.
   */
  private fun server(collections: Boolean = true) = fakeRomm { path, request ->
    json(
      when (path) {
        "platforms" ->
          "[${platform(1, "p1", "Game Boy", 3)}, ${platform(2, "p2", "NES", 2)}, " +
            "${platform(3, "p3", "N64", 0)}]"
        "roms" ->
          if (request.lastPlayed) page(emptyList())
          else {
            page(
              listOf(
                game(1, 1, "Alpha", day = 2),
                game(2, 1, "Bravo", day = 3),
                game(3, 1, "Zulu", day = 1),
                game(4, 2, "Contra", day = 4),
                game(5, 2, "Metroid", day = 5),
              ),
            )
          }
        "roms/identifiers" -> "[1, 2, 3, 4, 5]"
        "collections" ->
          if (collections)
            "[${collection(1, "Couch", listOf(2, 4))}, ${collection(2, "Solo", listOf(1))}, " +
              "${collection(3, "Zero", emptyList())}]"
          else "[]"
        "collections/smart" -> "[]"
        else -> return@fakeRomm respondError(HttpStatusCode.NotFound)
      },
    )
  }

  /** Launches and goes to the Library's [place] with R once the sync has filled it. */
  private fun ComposeUiTest.openLibrary(
    settings: Settings = Settings(),
    storage: File? = null,
    collections: Boolean = true,
    place: Place = Place.Platforms,
  ): HandheldData {
    val data =
      launchApp(
        temp,
        server(collections),
        storage = listOfNotNull(storage?.let { StorageTarget(it.path, "Test storage") }),
        settings = settings,
      )
    awaitTag("shelf:RecentlyAdded")
    press(List(place.ordinal) { Key.ButtonR1 })
    awaitTag("place:${place.name}")
    return data
  }

  /** Launches and opens the Game Boy's games. */
  private fun ComposeUiTest.openGameBoy(storage: File? = null) {
    openLibrary(storage = storage)
    assertFocused("library:platform:1")
    press(Key.ButtonA)
    awaitTag("shelf:platform:1")
  }

  @Test
  fun theListOpensAPlatformAndBackReturnsToIt() = runComposeUiTest {
    openLibrary()
    // The empty platform isn't listed.
    assertFocused("library:platform:1")
    onNodeWithTag("library:platform:3").assertDoesNotExist()
    onNodeWithTag("library:platform:1")
      .assertContentDescriptionEquals("Game Boy, 3 games")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    press(Key.DirectionRight)
    assertFocused("library:platform:2")
    press(Key.ButtonA)
    awaitTag("shelf:platform:2")
    assertFocused("game:4")
    press(Key.ButtonB)
    assertFocused("library:platform:2")
    // A screen reader opens a platform the same way.
    onNodeWithTag("library:platform:1").performSemanticsAction(SemanticsActions.OnClick)
    awaitTag("shelf:platform:1")
  }

  @Test
  fun shoulderButtonsStepBetweenPlatformsAndBackFocusesTheLastOne() = runComposeUiTest {
    openGameBoy()
    assertFocused("game:1")
    press(Key.DirectionRight)
    assertFocused("game:2")
    press(Key.ButtonR1)
    awaitTag("shelf:platform:2")
    assertFocused("game:4")
    // At the last platform, R stays put rather than going on to Downloads.
    press(Key.ButtonR1)
    assertFocused("game:4")
    onNodeWithText("Queue empty").assertDoesNotExist()
    // Each platform keeps its own focus.
    press(Key.ButtonL1)
    assertFocused("game:2")
    press(Key.ButtonR1)
    assertFocused("game:4")
    press(Key.ButtonB)
    assertFocused("library:platform:2")
  }

  @Test
  fun aGameOpensItsScreenAndItsMenuAndBackComesToIt() = runComposeUiTest {
    openGameBoy()
    assertFocused("game:1")
    press(listOf(Key.DirectionRight, Key.ButtonA))
    assertFocused("primary")
    press(Key.ButtonB)
    assertFocused("game:2")
    // X opens the game's menu, as on its page.
    press(Key.ButtonX)
    assertFocused("menu:open-with")
    press(Key.ButtonB)
    assertFocused("game:2")
    press(Key.ButtonB)
    assertFocused("library:platform:1")
  }

  @Test
  fun theOptionsSortAndJumpToALetter() = runComposeUiTest {
    openGameBoy()
    assertFocused("game:1")
    // Each sort is a row; tapping recently added chooses it, and it starts again at the newest
    // game.
    press(Key.ButtonSelect)
    assertFocused("options:sort:name")
    onNodeWithTag("options:sort:name").assertIsSelected()
    onNodeWithTag("options:sort:recently-added").performTouchInput { click() }
    onNodeWithTag("options:sort:recently-added").assertIsSelected()
    onNodeWithTag("options:sort:name").assertIsNotSelected()
    press(Key.ButtonB)
    assertFocused("game:2")
    // Sorting by name again comes back to the game that had focus then.
    press(listOf(Key.ButtonSelect, Key.ButtonA, Key.ButtonB))
    assertFocused("game:1")
    // Past the two sorts and the three filters come the letters: A, B and Z.
    press(Key.ButtonSelect)
    press(List(5) { Key.DirectionDown })
    press(listOf(Key.DirectionLeft, Key.DirectionLeft))
    assertFocused("options:jump:A")
    press(listOf(Key.DirectionRight, Key.DirectionRight, Key.ButtonA))
    assertFocused("game:3")
  }

  @Test
  fun eachGridKeepsItsOwnSortAndFilterAcrossLaunches() = runComposeUiTest {
    // The Game Boy was left sorted by recently added.
    val saved =
      LibrarySettings(
        views = mapOf(LibraryGrid.OfPlatform(1) to GridView(sort = LibrarySort.RecentlyAdded)),
      )
    val data = openLibrary(Settings(library = saved))
    press(Key.ButtonA)
    assertFocused("game:2")
    // The NES has its own, by name.
    press(Key.ButtonR1)
    awaitTag("shelf:platform:2")
    assertFocused("game:4")
    // Filtering the NES leaves the Game Boy's sort and filter alone.
    press(Key.ButtonSelect)
    press(List(3) { Key.DirectionDown } + listOf(Key.ButtonA, Key.ButtonB))
    awaitText("None on this device")
    val views = data.settings.settings.value.library.views
    assertEquals(GridView(filter = LibraryFilter.OnDevice), views[LibraryGrid.OfPlatform(2)])
    assertEquals(GridView(sort = LibrarySort.RecentlyAdded), views[LibraryGrid.OfPlatform(1)])
    press(Key.ButtonL1)
    assertFocused("game:2")
  }

  @Test
  fun theSelectedTabStaysInTheMiddle() = runComposeUiTest {
    openLibrary()
    fun middleOf(place: Place) =
      onNodeWithTag("places:tab:${place.name}").assertIsSelected().getBoundsInRoot().let {
        ((it.left + it.right) / 2).value
      }
    val middle = middleOf(Place.Platforms)
    // To the pixel, which each label is placed on.
    press(Key.ButtonR1)
    assertEquals(middle, middleOf(Place.Collections), 1f)
    press(listOf(Key.ButtonL1, Key.ButtonL1))
    assertEquals(middle, middleOf(Place.OnDevice), 1f)
  }

  @Test
  fun eachTabKeepsItsFocusAndTheLastOneShownStays() = runComposeUiTest {
    val data = openLibrary()
    assertFocused("library:platform:1")
    press(Key.ButtonL1)
    onNodeWithTag("places:tab:OnDevice").assertIsSelected()
    awaitText("No games on this device")
    press(listOf(Key.ButtonR1, Key.ButtonR1, Key.ButtonR1))
    onNodeWithTag("places:tab:AllGames").assertIsSelected()
    // All games is the whole library, in title order.
    assertFocused("game:1")
    press(listOf(Key.DirectionRight, Key.DirectionRight))
    assertFocused("game:4")
    assertEquals(LibraryTab.AllGames, data.settings.settings.value.library.tab)
    // Coming back to a tab focuses what it had focused.
    press(listOf(Key.ButtonL1, Key.ButtonL1))
    assertFocused("library:platform:1")
    press(listOf(Key.ButtonR1, Key.ButtonR1))
    assertFocused("game:4")
  }

  @Test
  fun theLibraryOpensOnTheTabShownLast() = runComposeUiTest {
    launchApp(
      temp,
      server(collections = true),
      settings = Settings(library = LibrarySettings(tab = LibraryTab.Collections)),
      open = OpenTarget.Library(null),
    )
    awaitFocused("library:collection:Regular:1")
    onNodeWithTag("places:tab:Collections").assertIsSelected()
  }

  @Test
  fun aSwipeAcrossThePageOrADragOfTheTabsSwitchesTabs() = runComposeUiTest {
    openLibrary()
    assertFocused("library:platform:1")
    // The platforms scroll up and down, so a swipe across moves the pages.
    onNodeWithTag("library:shelves").performTouchInput { swipeLeft() }
    awaitFocused("library:collection:Regular:1")
    onNodeWithTag("places:tab:Collections").assertIsSelected()
    // Dragging the tabs by one label's distance moves back one.
    fun middleOf(place: Place) =
      onNodeWithTag("places:tab:${place.name}").getBoundsInRoot().let {
        ((it.left + it.right) / 2).value
      }
    val distance = middleOf(Place.Collections) - middleOf(Place.Platforms)
    onNodeWithTag("places:tab:Platforms").performTouchInput {
      val y = centerY
      swipe(Offset(centerX, y), Offset(centerX + distance.dp.toPx(), y), durationMillis = 1_000)
    }
    awaitFocused("library:platform:1")
    onNodeWithTag("places:tab:Platforms").assertIsSelected()
  }

  @Test
  fun onDeviceHoldsOnlyTheGamesOnTheDevice() = runComposeUiTest {
    val storage = temp.newFolder()
    File(storage, "ROMs/p1").mkdirs()
    File(storage, "ROMs/p1/Zulu.bin").writeText("game")
    openLibrary(storage = storage, place = Place.OnDevice)
    assertFocused("game:3")
    onNodeWithTag("game:1").assertDoesNotExist()
    // Every game here is on the device, so nothing filters them.
    press(Key.ButtonSelect)
    assertFocused("options:sort:name")
    onNodeWithTag("options:filter:all").assertDoesNotExist()
  }

  @Test
  fun onDeviceStartsOnItsFirstGameWhateverArrivesFirst() = runComposeUiTest {
    val storage = temp.newFolder()
    File(storage, "ROMs/p1").mkdirs()
    // Alpha's file, by the server's name for it, and a local game.
    File(storage, "ROMs/p1/Yankee.bin").writeText("game")
    val local = File(storage, "ROMs/p1/Mystery.bin").apply { writeText("other") }
    val roms = CompletableDeferred<Unit>()
    val server = fakeRomm { path, request ->
      json(
        when (path) {
          "platforms" -> "[${platform(1, "p1", "Game Boy", 1)}]"
          "roms" ->
            if (request.lastPlayed) page(emptyList())
            else {
              roms.await()
              page(listOf(rom(1, "Alpha", 1, "p1", "Yankee.bin")))
            }
          "roms/identifiers" -> "[1]"
          "collections",
          "collections/smart" -> "[]"
          else -> return@fakeRomm respondError(HttpStatusCode.NotFound)
        },
      )
    }
    launchApp(
      temp,
      server,
      storage = listOf(StorageTarget(storage.path, "Test storage")),
      open = OpenTarget.Library(LibraryTab.OnDevice),
    )
    // Before the server's games arrive, both files are local games, and focus takes the first.
    awaitFocused("game:local:${local.path}")
    roms.complete(Unit)
    // Then Alpha shows, first, and focus moves to it rather than staying on the local game.
    awaitFocused("game:1")
  }

  @Test
  fun collectionsOpenTheirGamesAndShoulderButtonsStepBetweenThem() = runComposeUiTest {
    openLibrary()
    press(Key.ButtonR1)
    onNodeWithTag("places:tab:Collections").assertIsSelected()
    assertFocused("library:collection:Regular:1")
    onNodeWithTag("library:collection:Regular:1").assertContentDescriptionEquals("Couch, 2 games")
    press(Key.ButtonA)
    awaitTag("shelf:collection:Regular:1")
    // Couch's games in title order: Bravo, then Contra.
    assertFocused("game:2")
    onNodeWithTag("game:1").assertDoesNotExist()
    press(Key.ButtonR1)
    awaitTag("shelf:collection:Regular:2")
    assertFocused("game:1")
    // The empty collection isn't listed, so at Solo, the last, R stays.
    press(Key.ButtonR1)
    assertFocused("game:1")
    onNodeWithTag("shelf:collection:Regular:3").assertDoesNotExist()
    // Back returns to the tab, on the collection it was in.
    press(Key.ButtonB)
    assertFocused("library:collection:Regular:2")
    onNodeWithTag("places:tab:Collections").assertIsSelected()
    onNodeWithTag("library:collection:Regular:3").assertDoesNotExist()
  }

  @Test
  fun aPlatformsMenuAndItsGridsOptionsOpenOpenWithForItsGames() = runComposeUiTest {
    openLibrary()
    assertFocused("library:platform:1")
    press(Key.ButtonX)
    assertFocused("menu:open-with")
    press(Key.ButtonA)
    awaitText("Open Game Boy games with")
    press(Key.ButtonB)
    assertFocused("library:platform:1")
    press(listOf(Key.ButtonA, Key.ButtonSelect))
    awaitTag("options:open-with")
    onNodeWithTag("options:open-with").performSemanticsAction(SemanticsActions.OnClick)
    awaitText("Open Game Boy games with")
  }

  @Test
  fun aCollectionsMenuOpensOpenWithForEachOfItsPlatforms() = runComposeUiTest {
    openLibrary()
    press(Key.ButtonR1)
    assertFocused("library:collection:Regular:1")
    // Couch holds a Game Boy game and an NES game, which open in different apps.
    press(Key.ButtonX)
    assertFocused("menu:open-with:p1")
    onNodeWithTag("menu:open-with:p1").assertTextEquals("Open Game Boy games with")
    onNodeWithTag("menu:open-with:p2").assertTextEquals("Open NES games with")
    press(listOf(Key.DirectionDown, Key.ButtonA))
    awaitText("Open NES games in Couch with")
    onNodeWithText("Chosen for NES games in Couch").assertExists()
    awaitTag("openWith:opensIn")
    press(Key.ButtonB)
    assertFocused("library:collection:Regular:1")
    // Solo's games are all on one platform.
    press(listOf(Key.DirectionRight, Key.ButtonX))
    assertFocused("menu:open-with:p1")
    onNodeWithTag("menu:open-with:p1").assertTextEquals("Open with")
    onNodeWithTag("menu:open-with:p2").assertDoesNotExist()
  }

  @Test
  fun theHintsShowOnlyWithSomethingToDo() = runComposeUiTest {
    openLibrary(collections = false)
    assertFocused("library:platform:1")
    onNodeWithTag("hint:Menu").assertExists()
    onNodeWithTag("hint:Search").assertExists()
    press(Key.ButtonR1)
    awaitText("No collections")
    onNodeWithTag("hint:Menu").assertDoesNotExist()
    onNodeWithTag("hint:Confirm").assertDoesNotExist()
    press(Key.ButtonX)
    onNodeWithTag("menu:open-with").assertDoesNotExist()
    // On device has no games to sort.
    press(listOf(Key.ButtonL1, Key.ButtonL1))
    awaitText("No games on this device")
    onNodeWithTag("hint:Options").assertDoesNotExist()
    onNodeWithTag("hint:Search").assertExists()
    press(Key.ButtonSelect)
    onNodeWithTag("options:sort:name").assertDoesNotExist()
  }

  @Test
  fun coversShowWhichGamesAreOnTheDeviceAndTheOptionsFilter() = runComposeUiTest {
    // Zulu is in its platform's folder.
    val storage = temp.newFolder()
    File(storage, "ROMs/p1").mkdirs()
    File(storage, "ROMs/p1/Zulu.bin").writeText("game")
    openLibrary(storage = storage)
    // The list and its lower screen count the games on the device.
    awaitText("3 games, 1 on device")
    assertFocused("library:platform:1")
    onNodeWithTag("library:platform:1")
      .assertContentDescriptionEquals("Game Boy, 3 games, 1 on device")
    press(Key.ButtonA)
    assertFocused("game:1")
    // The covers mark it, and say so to a screen reader.
    onNodeWithTag("onDevice:3", useUnmergedTree = true).assertExists()
    onNodeWithTag("onDevice:1", useUnmergedTree = true).assertDoesNotExist()
    onNodeWithTag("game:3").assert(onDevice("On this device"))
    onNodeWithTag("game:1").assert(onDevice("Not on this device"))
    // Showing only the games on the device leaves Zulu. Past the two sorts, it's the second filter.
    press(Key.ButtonSelect)
    press(List(3) { Key.DirectionDown } + listOf(Key.ButtonA, Key.ButtonB))
    assertFocused("game:3")
    onNodeWithTag("game:1").assertDoesNotExist()
    // Then those not on the device, then all of them.
    press(Key.ButtonSelect)
    press(List(4) { Key.DirectionDown } + Key.ButtonA)
    onNodeWithTag("game:3").assertDoesNotExist()
    press(listOf(Key.DirectionUp, Key.DirectionUp, Key.ButtonA, Key.ButtonB))
    assertFocused("game:1")
  }

  @Test
  fun aFilterThatLeavesNothingSaysSoAndClearsTheFocusedGame() = runComposeUiTest {
    openGameBoy()
    assertFocused("game:1")
    onNodeWithTag("hint:Confirm").assertExists()
    press(Key.ButtonSelect)
    press(List(3) { Key.DirectionDown } + listOf(Key.ButtonA, Key.ButtonB))
    awaitText("None on this device")
    onNodeWithTag("hint:Confirm").assertDoesNotExist()
    // The lower screen goes on to the platform once focus has rested.
    waitUntil { onAllNodesWithText("Alpha").fetchSemanticsNodes().isEmpty() }
    // The options are still there, to filter back.
    onNodeWithTag("hint:Options").assertExists()
  }

  @Test
  fun focusStaysOnItsGameAsASyncAddsGamesBeforeIt() = runComposeUiTest {
    val first = listOf(game(1, 1, "Alpha", 2), game(2, 1, "Bravo", 3), game(3, 1, "Zulu", 1))
    val added = (10..30).map { game(it, 1, "Mike $it", 4) }
    val served = AtomicReference(first)
    val data =
      launchApp(
        temp,
        fakeRomm { path, request ->
          json(
            when (path) {
              "platforms" -> "[${platform(1, "p1", "Game Boy", served.get().size)}]"
              "roms" -> page(if (request.lastPlayed) emptyList() else served.get())
              "roms/identifiers" ->
                if (served.get() == first) "[1, 2, 3]" else "[1, 2, 3, ${(10..30).joinToString()}]"
              "collections",
              "collections/smart" -> "[]"
              else -> return@fakeRomm respondError(HttpStatusCode.NotFound)
            },
          )
        },
      )
    awaitTag("shelf:RecentlyAdded")
    press(List(Place.AllGames.ordinal) { Key.ButtonR1 })
    assertFocused("game:1")
    press(listOf(Key.DirectionRight, Key.DirectionRight))
    assertFocused("game:3")
    // The next sync brings games that sort before it, which push it to a later row.
    served.set(first + added)
    data.romm.syncNow()
    waitUntil(timeoutMillis = 5_000) { runBlocking { data.library.rom(30) } != null }
    waitForIdle()
    assertFocused("game:3")
  }

  private companion object {
    fun onDevice(state: String) =
      SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)

    fun game(id: Int, platform: Int, name: String, day: Int) =
      rom(id, name, platform, "p$platform", "$name.bin", added = "2024-01-0$day")
  }
}
