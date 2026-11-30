@file:OptIn(ExperimentalTestApi::class)

package dev.sargunv.handheld.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.saves.SaveCopy
import dev.sargunv.handheld.data.saves.SaveOrigin
import dev.sargunv.handheld.data.saves.SaveState
import dev.sargunv.handheld.data.saves.SaveStatus
import dev.sargunv.handheld.data.settings.LibraryTab
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.platform.PlatformSlug
import dev.sargunv.handheld.ui.about.AppInfo
import dev.sargunv.handheld.ui.design.DesignScreen
import dev.sargunv.handheld.ui.design.catalog.fakeFrame
import dev.sargunv.handheld.ui.game.FakeLauncher
import dev.sargunv.handheld.ui.manual.GameManual
import dev.sargunv.handheld.ui.manual.manualOf
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.places.Place
import dev.sargunv.handheld.ui.play.AchievementItem
import dev.sargunv.handheld.ui.play.GameAchievements
import dev.sargunv.handheld.ui.play.PlayLowerContent
import dev.sargunv.handheld.ui.play.QuickMenu
import dev.sargunv.handheld.ui.play.QuickMenuSession
import dev.sargunv.handheld.ui.play.QuickMenuState
import dev.sargunv.handheld.ui.play.SlotAction
import dev.sargunv.handheld.ui.play.StateSlot
import dev.sargunv.handheld.ui.play.StateSlotsPanel
import dev.sargunv.handheld.ui.saves.SaveConflict
import dev.sargunv.handheld.ui.saves.SaveVersion
import dev.sargunv.handheld.ui.settings.SettingsSection
import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** Every screen of the app in its main states. */
internal val Shots: List<Shot> =
  listOf(
    // Sign in.
    Shot("sign-in", "address") {
      app(signedIn = false)
      awaitFocused("address")
    },
    Shot("sign-in", "code") {
      app(signedIn = false)
      awaitFocused("address")
      press(Key.ButtonA)
      onNode(hasSetTextAction()).performTextReplacement("romm.example.com")
      activate("continue")
      awaitText("K7PX")
    },
    Shot("sign-in", "token") {
      app(signedIn = false)
      awaitFocused("address")
      press(Key.ButtonA)
      onNode(hasSetTextAction()).performTextReplacement("romm.example.com")
      activate("continue")
      activate("token")
      awaitText("Sign in with an API token")
    },
    // Home.
    Shot("home", "default") { home() },
    Shot("home", "first-sync") {
      app(syncs = CompletableDeferred())
      awaitTag("home:placeholders")
    },
    Shot("home", "platform") {
      home()
      press(Key.DirectionDown)
      awaitFocusedPrefix("platform:")
    },
    Shot("home", "collection") {
      home()
      press(listOf(Key.DirectionDown, Key.DirectionDown))
      awaitFocusedPrefix("collection:")
    },
    Shot("home", "options") {
      home()
      press(Key.ButtonSelect)
      awaitFocusedPrefix("options:")
    },
    Shot("home", "menu") {
      home()
      press(Key.ButtonX)
      awaitFocusedPrefix("menu:")
    },
    Shot("main-menu", "default") {
      home()
      press(Key.ButtonStart)
      awaitFocused("main:Home")
    },
    // Search.
    Shot("search", "start") {
      search(null)
      awaitText("Search by title")
    },
    Shot("search", "results") {
      search("final")
      awaitTag("search:results")
      // The lower screen describes the result that has focus.
      press(Key.DirectionDown)
      awaitFocusedPrefix("game:")
    },
    Shot("search", "no-matches") {
      search("zelda breath")
      awaitText("No matches")
    },
    // Library.
    Shot("library", "on-device") {
      libraryGames(LibraryTab.OnDevice, FakeLibrary.roms.filter { it.onDevice })
    },
    Shot("library", "platforms") { libraryTab(LibraryTab.Platforms, "library:platform:") },
    Shot("library", "collections") { libraryTab(LibraryTab.Collections, "library:collection:") },
    Shot("library", "all-games") { libraryGames(LibraryTab.AllGames, FakeLibrary.roms) },
    Shot("library", "platform") { gameCubeGames() },
    Shot("library", "collection") {
      app(OpenTarget.LibraryCollection(CollectionKind.Regular, 1))
      awaitTag("shelf:collection:Regular:1")
      awaitFocusedPrefix("game:")
    },
    Shot("library", "options") {
      gameCubeGames()
      press(Key.ButtonSelect)
      awaitFocused("options:sort")
    },
    Shot("library", "platform-menu") {
      libraryTab(LibraryTab.Platforms, "library:platform:")
      press(Key.ButtonX)
      awaitFocusedPrefix("menu:open-with")
    },
    Shot("library", "collection-menu") {
      libraryTab(LibraryTab.Collections, "library:collection:")
      press(Key.ButtonX)
      awaitFocusedPrefix("menu:open-with")
    },
    // Game.
    Shot("game", "on-device") { advanceWars() },
    Shot("game", "not-downloaded") { game(FakeLibrary.BanjoKazooie, "Download") },
    Shot("game", "downloading") {
      val data = app(OpenTarget.Game(FakeLibrary.Burnout.id.toLong()))
      queueDownloads(data)
      awaitNode("the download's progress", hasTestTag("primary") and hasText("42%", true))
    },
    Shot("game", "local") {
      app(OpenTarget.Local(localGame))
      awaitNode("Play", hasTestTag("primary") and hasText("Play"))
    },
    Shot("game", "no-art") { game(FakeLibrary.Ico, "Play") },
    Shot("game", "saves") {
      advanceWars()
      scrollTo("game:saves")
    },
    Shot("game", "achievements") {
      advanceWars()
      scrollTo("game:achievements")
    },
    Shot("game", "menu") {
      advanceWars()
      press(Key.ButtonX)
      awaitFocusedPrefix("menu:")
    },
    Shot("details", "default") {
      advanceWars()
      press(Key.ButtonX)
      activate("menu:details")
      awaitTag("details:header")
    },
    Shot("save-history", "default") { saveHistory() },
    Shot("save-history", "restore") {
      saveHistory()
      press(Key.ButtonA)
      awaitFocused("restore:cancel")
    },
    Shot("open-with", "default") {
      advanceWars()
      press(Key.ButtonX)
      activate("menu:open-with")
      awaitFocusedPrefix("app:")
      if (hasLower) awaitTag("openWith:rule")
    },
    Shot("manual", "default") {
      advanceWars()
      press(Key.ButtonX)
      activate("menu:manual")
      awaitDescription("Page 1 of 6")
    },
    // Downloads.
    Shot("downloads", "queue") {
      val data = app(OpenTarget.AtPlace(Place.Downloads))
      queueDownloads(data)
      awaitFocusedPrefix("download:")
      awaitText("42%")
    },
    Shot("downloads", "empty") {
      app(OpenTarget.AtPlace(Place.Downloads))
      awaitText("Queue empty")
    },
    // Settings.
    Shot("settings", "romm") { settings(SettingsSection.RomM) },
    Shot("settings", "open-with") {
      settings(SettingsSection.OpenWith)
      awaitTag("settings:openWith:gba")
    },
    Shot("settings", "built-in-player") {
      settings(SettingsSection.BuiltInPlayer)
      awaitTag("settings:ra:account")
      if (hasLower) awaitText("1240 hardcore")
    },
    Shot("settings", "built-in-player-signed-out") {
      app(OpenTarget.Settings(SettingsSection.BuiltInPlayer), retroAchievements = false)
      awaitFocused(SettingsSection.BuiltInPlayer.tag)
      awaitTag("settings:ra:username")
      if (hasLower) awaitText("Not signed in")
    },
    Shot("settings", "storage") {
      settings(SettingsSection.Storage)
      awaitText("SD card")
    },
    Shot("settings", "about") { settings(SettingsSection.About) },
    // About.
    Shot("about", "default") { about() },
    Shot("about", "licence") {
      about()
      press(Key.ButtonA)
      awaitFocused("licence")
    },
    // Save conflicts.
    Shot("save-conflict", "default") {
      val now = Clock.System.now()
      val conflict =
        SaveConflict(
          FakeLibrary.AdvanceWars.title,
          device = SaveVersion(now - 3.hours, 64 * 1024),
          server = SaveVersion(now - 1.days, 64 * 1024),
        )
      advanceWars(FakeLauncher(conflict))
      press(Key.ButtonA)
      awaitFocused(SaveCopy.Device.name)
    },
    // The quick menu, over a paused game.
    Shot("quick-menu", "main") {
      quickMenu {}
      awaitFocused("quick:resume")
      awaitText("Manual")
    },
    Shot("quick-menu", "quit") {
      quickMenu {}
      awaitFocused("quick:resume")
      awaitText("Manual")
      // Down to the last entry, however many there are.
      while (onAllNodes(hasTestTag("quick:quit") and isFocused()).fetchSemanticsNodes().isEmpty()) {
        press(Key.DirectionDown)
      }
    },
    Shot("quick-menu", "slots") {
      quickMenu { it.pick(SlotAction.Save) }
      awaitFocusedPrefix("slot:")
    },
    Shot("quick-menu", "overwrite") {
      quickMenu {
        it.pick(SlotAction.Save)
        it.choose(Slots[1])
      }
      awaitFocusedPrefix("overwrite:")
    },
    Shot("quick-menu", "achievements") {
      quickMenu { it.showAchievements() }
      awaitText("3 of 6 unlocked")
    },
    Shot("quick-menu", "settings") {
      quickMenu { it.showSettings() }
      awaitFocused("settings:aButton")
    },
    Shot("quick-menu", "manual") {
      quickMenu { it.showManual() }
      awaitDescription("Page 1 of 6")
    },
    // The lower screen during play.
    Shot("play-lower", "resting", upper = false) {
      playing(awake = false)
      awaitTag("play:resting")
    },
    Shot("play-lower", "awake", upper = false) {
      playing(awake = true)
      await("the manual") { manual }
      awaitDescription("Page 1 of 6")
      awaitText("3 of 6 unlocked")
    },
  )

/** Home, synced, with the last game played focused and every shelf there. */
private fun Stage.home() {
  app()
  val cover = "RecentlyPlayed:${FakeLibrary.AdvanceWars.id}"
  awaitFocused(cover)
  // Home knows the game is on the device once its folder has been read.
  awaitNode("on this device", hasTestTag(cover) and hasContentDescription("on this device", true))
}

/** Search over Home, with [query] typed when there's one. */
private fun Stage.search(query: String?) {
  home()
  press(Key.ButtonY)
  awaitNode("the search field", hasSetTextAction())
  if (query != null) onNode(hasSetTextAction()).performTextInput(query)
}

/** The Library on [tab], with focus on an item whose tag starts with [focus]. */
private fun Stage.libraryTab(tab: LibraryTab, focus: String) {
  app(OpenTarget.Library(tab))
  awaitTag("library:tab:${tab.name}")
  awaitFocusedPrefix(focus)
}

/**
 * The Library's grid of games on [tab], which holds [roms] and the local game, with focus on the
 * first by name. The server's games and the device's arrive apart, so focus can rest on a grid of
 * some of them before it shows them all.
 */
private fun Stage.libraryGames(tab: LibraryTab, roms: List<FakeRom>) {
  app(OpenTarget.Library(tab))
  awaitTag("library:tab:${tab.name}")
  val first = roms.minBy { it.title.lowercase() }
  awaitNodes(
    "${roms.size + 1} games, with focus on ${first.title}",
    hasText("${roms.size + 1} games", substring = true),
    hasTestTag("game:${first.id}") and isFocused(),
  )
}

/** The GameCube's games, with a cover of every kind: downloads, a local game and art. */
private fun Stage.gameCubeGames() {
  val data = app(OpenTarget.LibraryPlatform(PlatformSlug("ngc")))
  queueDownloads(data)
  awaitTag("shelf:platform:2")
  awaitFocusedPrefix("game:")
  // The grid shows the queue once its covers say so; the failed download is in the same queue.
  for (rom in listOf(FakeLibrary.Burnout, FakeLibrary.FireEmblem)) {
    awaitNode(
      "${rom.title} downloading",
      hasTestTag("game:${rom.id}") and
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Downloading"),
    )
  }
  awaitDescription("not on your server")
}

/** The Game page of [rom], once its primary action says [primary]. */
private fun Stage.game(rom: FakeRom, primary: String) {
  app(OpenTarget.Game(rom.id.toLong()))
  awaitNode(primary, hasTestTag("primary") and hasText(primary, substring = true))
}

/**
 * The Game page of the game with everything, once its saves and achievements have loaded. Its
 * built-in save lost a conflict to RomM's, so the save history keeps the device's copy.
 */
private fun Stage.advanceWars(launcher: FakeLauncher = FakeLauncher()) {
  val data = app(OpenTarget.Game(FakeLibrary.AdvanceWars.id.toLong()), launcher = launcher)
  awaitFocused("primary")
  awaitNode("Play", hasTestTag("primary") and hasText("Play"))
  lostASaveConflict(data)
  awaitText("Saved on Steam Deck")
  awaitText("3 of 6 unlocked")
}

/** Advance Wars' Save history, with focus on its newest earlier save. */
private fun Stage.saveHistory() {
  advanceWars()
  press(Key.ButtonX)
  activate("menu:save-history")
  awaitFocusedPrefix("save:")
  awaitText("Only on this device")
}

/** Presses Down until the element tagged [tag] has scrolled to the upper screen's top half. */
private fun Stage.scrollTo(tag: String) {
  // The upper screen is the root's top in either layout: all of it alone, or the frame's top.
  val upper = if (hasLower) 1080f else onRoot().fetchSemanticsNode().size.height.toFloat()
  repeat(40) {
    // Its position, unlike its bounds, isn't clipped to what shows.
    if (onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y < upper / 2) return
    press(Key.DirectionDown)
  }
  error("$tag didn't scroll into view")
}

/** Settings on [section], focused. */
private fun Stage.settings(section: SettingsSection) {
  app(OpenTarget.Settings(section))
  awaitFocused(section.tag)
}

private val SettingsSection.tag
  get() = "settings:$name"

/** About, with the first component focused. */
private fun Stage.about() {
  settings(SettingsSection.About)
  activate("settings:about:open")
  awaitFocusedPrefix("component:")
}

/** What About says about this build: its version and some of the components it's built from. */
internal fun appInfo(): AppInfo {
  val licences = File(System.getProperty("handheld.licences") ?: "../licences/licenses")
  fun licence(id: String) = File(licences, "$id.json").readText()
  fun component(id: String, name: String, version: String, licence: String, about: String) =
    """{"uniqueId": ${quote(id)}, "name": ${quote(name)}, "artifactVersion": "$version",
    "description": ${quote(about)}, "licenses": ["$licence"]}"""
  val components =
    listOf(
      component(
        "org.jetbrains.compose.ui:ui",
        "Compose Multiplatform",
        "1.12.2",
        "Apache-2.0",
        "Declarative UI for Kotlin",
      ),
      component("io.coil-kt.coil3:coil", "Coil", "3.3.0", "Apache-2.0", "Image loading"),
      component("io.ktor:ktor-client-core", "Ktor", "3.3.1", "Apache-2.0", "HTTP client"),
      component(
        "org.apache.pdfbox:pdfbox",
        "Apache PDFBox",
        "3.0.5",
        "Apache-2.0",
        "Reads and draws PDF documents",
      ),
      component(
        "app.cash.sqldelight:runtime",
        "SQLDelight",
        "2.1.0",
        "Apache-2.0",
        "Typesafe SQL",
      ),
      component(
        "io.github.g0dkar:qrcode-kotlin",
        "qrcode-kotlin",
        "4.5.0",
        "MIT",
        "QR codes in Kotlin",
      ),
      component("crates.io:rcheevos@12.1.0", "rcheevos", "12.1.0", "MIT", "RetroAchievements"),
    )
  val json =
    """{"libraries": [${components.joinToString()}],
    "licenses": {"Apache-2.0": ${licence("Apache-2.0")}, "MIT": ${licence("MIT")}}}"""
  return AppInfo("1.0.0") { json }
}

/** The quick menu over a paused game, opened, then as [setUp] leaves it. */
private fun Stage.quickMenu(setUp: (QuickMenuState) -> Unit) {
  show {
    val scope = rememberCoroutineScope()
    val manual = rememberManual()
    val menu = remember { QuickMenuState(Session, scope) }
    // It opens once the manual is there, so the menu lists it.
    LaunchedEffect(menu, manual != null) {
      if (manual == null) return@LaunchedEffect
      menu.open()
      setUp(menu)
    }
    Screens(
      layout,
      primary = {
        GameFrame()
        QuickMenu(menu, manual = manual)
      },
      secondary = { StateSlotsPanel(menu) },
    )
  }
  await("the manual") { manual }
}

/** A game during play, with its lower screen [awake] or resting. */
private fun Stage.playing(awake: Boolean) {
  show {
    val manual = rememberManual()
    Screens(
      layout,
      primary = { GameFrame() },
      secondary = {
        // As PlayLowerScreen draws it, whose timers would change it as the render waits.
        DesignScreen(backdrop = awake) {
          PlayLowerContent(
            FakeLibrary.AdvanceWars.title,
            Record,
            "mgba",
            manual,
            { PlayAchievements },
            awake = awake,
            labelShows = !awake,
            {},
            {},
          )
        }
      },
    )
  }
}

/** [FakeLibrary.AdvanceWars]'s manual, once the library has synced; [Stage.manual] holds it too. */
@Composable
private fun Stage.rememberManual(): GameManual? {
  val data = rememberData(signedIn = true, syncs = remember { CompletableDeferred(Unit) })
  val loaded by
    produceState<GameManual?>(null) {
      data.romm.sync.first { it.isDone }
      value = data.manualOf(GameKey.Romm(FakeLibrary.AdvanceWars.id.toLong()))
      manual = value
    }
  return loaded
}

/** A paused game's picture, filling the screen as the session draws it. */
@Composable
internal fun GameFrame() {
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    Image(
      remember { fakeFrame(1) },
      contentDescription = null,
      contentScale = ContentScale.Fit,
      filterQuality = FilterQuality.None,
      modifier = Modifier.fillMaxSize(),
    )
  }
}

private val now = Clock.System.now()

private val Slots =
  listOf(
    StateSlot(1, now - 2.days, fakeFrame(0)),
    StateSlot(2, now - 3.hours, fakeFrame(2)),
    StateSlot(3, now - 5.minutes, fakeFrame(3)),
    StateSlot(4),
    StateSlot(5),
    StateSlot(6),
  )

private val PlayAchievements =
  GameAchievements.Ready(
    FakeLibrary.AdvanceWars.title,
    hardcore = false,
    items =
      AdvanceWarsAchievements.mapIndexed { index, (title, description, points) ->
        AchievementItem(
          index + 1L,
          title,
          description,
          points,
          unlocked = index < 3,
          progress = "7/12".takeIf { index == 5 },
        )
      },
  )

internal object Session : QuickMenuSession {
  override val title = FakeLibrary.AdvanceWars.title
  override val hardcore = false
  override val achievementsOn = true
  override val settings = MutableStateFlow(Settings())

  override fun updateSettings(change: (Settings) -> Settings) = settings.update(change)

  override suspend fun slots() = Slots

  override suspend fun saveState(slot: Int): String? = null

  override suspend fun loadState(slot: Int): String? = null

  override fun setFastForward(on: Boolean) {}

  override suspend fun achievements(): GameAchievements = PlayAchievements

  override fun resume() {}

  override fun quit() {}
}

private val Record =
  GameRecord(
    lastPlayed = now - 1.days,
    saves =
      listOf(
        SaveStatus(
          emulator = "mgba",
          state = SaveState.Synced,
          checkedAt = now - 20.minutes,
          syncedAt = now - 20.minutes,
          origin = SaveOrigin.OtherDevice("Steam Deck"),
        ),
      ),
    savesSync = true,
  )
