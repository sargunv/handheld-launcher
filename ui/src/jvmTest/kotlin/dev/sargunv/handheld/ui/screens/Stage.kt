@file:OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)

package dev.sargunv.handheld.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.LocalSystemTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.SystemTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.SecretStore
import dev.sargunv.handheld.data.Vault
import dev.sargunv.handheld.data.achievements.RetroAchievementsAccount
import dev.sargunv.handheld.data.achievements.RetroAchievementsClient
import dev.sargunv.handheld.data.achievements.RetroAchievementsSignIn
import dev.sargunv.handheld.data.auth.DeviceDescription
import dev.sargunv.handheld.data.auth.RommCredentials
import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.downloads.StorageTarget
import dev.sargunv.handheld.data.httpClient
import dev.sargunv.handheld.data.romm.SyncStatus
import dev.sargunv.handheld.data.saves.SaveCopy
import dev.sargunv.handheld.data.saves.SaveSyncResult
import dev.sargunv.handheld.data.saves.builtInGameSave
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.ui.App
import dev.sargunv.handheld.ui.AppPlatform
import dev.sargunv.handheld.ui.TestServer
import dev.sargunv.handheld.ui.dualscreen.DualScreen
import dev.sargunv.handheld.ui.dualscreen.DualScreenLayout
import dev.sargunv.handheld.ui.focus.FocusRoot
import dev.sargunv.handheld.ui.game.AppCatalog
import dev.sargunv.handheld.ui.game.FakeLauncher
import dev.sargunv.handheld.ui.game.GameLauncher
import dev.sargunv.handheld.ui.game.InstalledApp
import dev.sargunv.handheld.ui.game.RomHeaderField
import dev.sargunv.handheld.ui.game.RomHeaders
import dev.sargunv.handheld.ui.input.ActionInputRoot
import dev.sargunv.handheld.ui.input.HeldKeys
import dev.sargunv.handheld.ui.input.trackHeldKeys
import dev.sargunv.handheld.ui.manual.GameManual
import dev.sargunv.handheld.ui.places.OpenTarget
import dev.sargunv.handheld.ui.press
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image

/**
 * Where a [Shot] shows its state: a test of the app's UI, in [layout], in the theme [dark] picks,
 * with a device whose storage, in [temp], holds the games [FakeLibrary] has on the device.
 */
internal class Stage(
  private val ui: SkikoComposeUiTest,
  val layout: DualScreenLayout,
  private val temp: File,
) : ComposeUiTest by ui {
  var dark by mutableStateOf(false)

  /** The manual of the game during play, once it's loaded. */
  @Volatile var manual: GameManual? = null

  /** Whether the lower screen shows, beside the upper. */
  val hasLower = layout == DualScreenLayout.Frame

  /** Runs the fake server's held downloads and the RetroAchievements account. */
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  /** The device's two storage volumes. Its games are on the first. */
  val storage =
    listOf(
      StorageTarget(File(temp, "internal").path, "Internal storage", "primary"),
      StorageTarget(File(temp, "card").path, "SD card", "card"),
    )

  init {
    val root = File(storage.first().root)
    for (rom in FakeLibrary.roms.filter { it.onDevice }) {
      File(root, rom.path).apply { parentFile.mkdirs() }.writeText(rom.title)
    }
    File(root, FakeLibrary.LocalGameFile).apply { parentFile.mkdirs() }.writeText("Ikaruga")
    File(storage[1].root).mkdirs()
  }

  /** The local game's file. */
  val localGame: String = File(storage.first().root, FakeLibrary.LocalGameFile).path

  fun close() = scope.cancel()

  /** Shows [content] in the theme [dark] picks. */
  fun show(content: @Composable () -> Unit) {
    ui.setContent {
      CompositionLocalProvider(
        LocalSystemTheme provides if (dark) SystemTheme.Dark else SystemTheme.Light,
        content = content,
      )
    }
  }

  /** Data for the app, whose RomM client talks to the fake server, made in the composition. */
  @Composable
  fun rememberData(signedIn: Boolean, syncs: CompletableDeferred<Unit>): HandheldData {
    val appScope = rememberCoroutineScope()
    return remember {
      val dataDir = File(temp, "data").apply { mkdirs() }
      HandheldData(
          credentials =
            if (signedIn) {
              Vault.InMemory(
                RommCredentials(TestServer, "rmm_token", 1, "player", "thor", AllScopes),
              )
            } else {
              Vault.InMemory()
            },
          library = LibraryCache.open(path = null),
          dataDir = dataDir,
          cacheDir = dataDir,
          settingsFile = dataDir.resolve("settings.json"),
          storage = { storage },
          scope = appScope,
          engine = fakeServer(scope, syncs)(),
        )
        .also(::knowCoverShapes)
    }
  }

  /**
   * Shows the app, signed in unless [signedIn] is false, and opens [open] once signed in. Its
   * library syncs once [syncs] completes, and when it's complete, this waits for the sync. It plays
   * games with [launcher].
   */
  fun app(
    open: OpenTarget? = null,
    signedIn: Boolean = true,
    syncs: CompletableDeferred<Unit> = CompletableDeferred(Unit),
    launcher: GameLauncher = FakeLauncher(),
    retroAchievements: Boolean = true,
  ): HandheldData {
    lateinit var data: HandheldData
    val platform =
      AppPlatform(
        DeviceDescription("install-1", "Thor", "android", "1.0.0"),
        launcher,
        Apps,
        Headers,
        retroAchievementsSignIn(signedIn = retroAchievements),
        appInfo(),
      )
    show {
      val heldKeys = remember { HeldKeys() }
      data = rememberData(signedIn, syncs)
      remember { (launcher as? FakeLauncher)?.plays = data.adopter.unfinished }
      App(
        layout,
        heldKeys,
        data,
        platform,
        remember { File(temp, "covers").apply { mkdirs() } },
        Modifier.trackHeldKeys(heldKeys),
        openRequests = remember { if (open != null) flowOf(open) else emptyFlow() },
      )
    }
    waitForIdle()
    // The page headers show the sync's state, so the shot waits for the sync it lets happen.
    if (signedIn && syncs.isCompleted) {
      await("the sync") { data.romm.sync.value.takeIf { it == SyncStatus.Synced } }
    }
    return data
  }

  /**
   * Queues three downloads: one that fails, one that's under way, held part of the way, and one
   * that waits behind it. It waits for the library to sync first, and then for each to get there.
   */
  fun queueDownloads(data: HandheldData) {
    fun status(rom: FakeRom) = runBlocking {
      data.downloads.statuses().first()[rom.id.toLong()]
    }
    fun enqueue(rom: FakeRom) {
      val synced =
        await("${rom.title} to sync") {
          runBlocking { data.library.rom(rom.id.toLong()) }
        }
      data.downloads.enqueue(synced)
    }
    // The download that fails goes first, so the one that holds is the one under way.
    enqueue(FakeLibrary.Godzilla)
    await("${FakeLibrary.Godzilla.title}'s download to fail") {
      status(FakeLibrary.Godzilla) as? RomStatus.Failed
    }
    enqueue(FakeLibrary.Burnout)
    enqueue(FakeLibrary.FireEmblem)
    await("${FakeLibrary.Burnout.title}'s download to hold") {
      (status(FakeLibrary.Burnout) as? RomStatus.Downloading)?.takeIf {
        it.bytesDownloaded >= (it.totalBytes * DownloadedPart).toLong()
      }
    }
  }

  /**
   * Plays [FakeLibrary.AdvanceWars] in the built-in player on this device, offline, then syncs, so
   * its save conflicts with RomM's newer one, and keeps RomM's: the save history keeps the device's
   * copy, from five hours ago.
   */
  fun lostASaveConflict(data: HandheldData) {
    val rom = FakeLibrary.AdvanceWars
    val sync = await("save sync") { data.saveSync.value }
    val saves = data.builtInSaveFolders.saves
    val folder = saves.folderOf(GameKey.Romm(rom.id.toLong()))
    val saveRam = File(saves.saveRamOf(folder, File(storage.first().root, rom.path).path))
    saveRam.parentFile.mkdirs()
    saveRam.writeText("Played on the train")
    saveRam.setLastModified((Clock.System.now() - 5.hours).toEpochMilliseconds())
    val save = builtInGameSave(rom.id.toLong(), "mgba_libretro", saveRam)
    runBlocking {
      val conflict = sync.sync(save) as SaveSyncResult.Conflict
      sync.resolve(save, conflict, SaveCopy.Server)
    }
  }

  /** Waits until [find] finds something, and returns it. */
  fun <T : Any> await(what: String, find: () -> T?): T {
    var found: T? = null
    try {
      waitUntil("$what", TimeoutMillis) { find().also { found = it } != null }
    } catch (e: Throwable) {
      throw IllegalStateException("Timed out waiting for $what", e)
    }
    waitForIdle()
    return found!!
  }

  /** Waits for an element that [matcher] matches. */
  fun awaitNode(what: String, matcher: SemanticsMatcher) {
    await(what) { onAllNodes(matcher).fetchSemanticsNodes().firstOrNull() }
  }

  /** Waits until each of [matchers] matches an element, all at once. */
  fun awaitNodes(what: String, vararg matchers: SemanticsMatcher) {
    await(what) {
      Unit.takeIf { matchers.all { onAllNodes(it).fetchSemanticsNodes().isNotEmpty() } }
    }
  }

  fun awaitTag(tag: String) = awaitNode("element $tag", hasTestTag(tag))

  fun awaitText(text: String) = awaitNode("text \"$text\"", hasText(text, substring = true))

  fun awaitDescription(text: String) =
    awaitNode("description \"$text\"", hasContentDescription(text, substring = true))

  fun awaitFocused(tag: String) = awaitNode("focus on $tag", hasTestTag(tag) and isFocused())

  /** Waits for focus on an element whose tag starts with [prefix]. */
  fun awaitFocusedPrefix(prefix: String) =
    awaitNode("focus on $prefix…", isFocused() and hasTagPrefix(prefix))

  private fun hasTagPrefix(prefix: String) =
    SemanticsMatcher("tag starts with $prefix") {
      it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

  /** Activates the element tagged [tag], as a tap or a screen reader would. */
  fun activate(tag: String) {
    awaitTag(tag)
    onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    waitForIdle()
  }

  fun press(keys: List<Key>) = ui.press(keys)

  fun press(key: Key) = ui.press(key)
}

/** Shows [primary] on the upper screen and [secondary] on the lower, with input and focus. */
@Composable
internal fun Screens(
  layout: DualScreenLayout,
  primary: @Composable () -> Unit,
  secondary: @Composable () -> Unit,
) {
  val heldKeys = remember { HeldKeys() }
  ActionInputRoot(heldKeys, Modifier.trackHeldKeys(heldKeys)) {
    FocusRoot { DualScreen(layout, primary = primary, secondary = secondary) }
  }
}

/** How long a render waits for a state before it gives up. */
private const val TimeoutMillis = 30_000L

/** What a sign-in that allowed uploads holds. */
private val AllScopes = listOf("roms.read", "roms.write", "tasks.run")

/** The apps installed on the device: emulators, and an app that isn't one. */
private val Apps = AppCatalog {
  listOf(
    InstalledApp("com.retroarch", "RetroArch"),
    InstalledApp("org.dolphinemu.dolphinemu", "Dolphin"),
    InstalledApp("com.github.stenzek.duckstation", "DuckStation"),
    InstalledApp("me.magnum.melonds", "melonDS"),
    InstalledApp("it.dbtecno.pizzaboygbapro", "Pizza Boy GBA Pro"),
    InstalledApp("xyz.aethersx2.android", "NetherSX2"),
    InstalledApp("com.example.notes", "Notes"),
  )
}

/** What a Game Boy Advance cartridge's header says about itself. */
private val Headers = RomHeaders { _, _ ->
  listOf(
    RomHeaderField(RomHeaderField.Key.TITLE, RomHeaderField.Value.Text("ADVANCEWARS")),
    RomHeaderField(RomHeaderField.Key.GAME_CODE, RomHeaderField.Value.Text("AWRE")),
    RomHeaderField(RomHeaderField.Key.ROM_SIZE, RomHeaderField.Value.Size(4L * MiB)),
  )
}

/**
 * The device's RetroAchievements account, signed in unless [signedIn] is false, on a server that
 * only this process can reach.
 */
private fun Stage.retroAchievementsSignIn(signedIn: Boolean): RetroAchievementsSignIn {
  val client =
    RetroAchievementsClient(
      "HandheldLauncher/screens",
      httpClient(
        MockEngine {
          respond(
            """{"Success": true, "User": "player", "Token": "ra_token", "Score": 1240,
            "SoftcoreScore": 385}""",
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
          )
        },
      ),
    )
  val account = RetroAchievementsAccount("player", "ra_token").takeIf { signedIn }
  return RetroAchievementsSignIn(
    SecretStore(Vault.InMemory(account)),
    client,
    scope,
  )
}

/**
 * Notes the shape of each of the fake server's covers in [data], as a device that has shown them
 * before knows them, so the shots show each cover at its art's shape rather than its box's.
 */
private fun knowCoverShapes(data: HandheldData) {
  val covers = File(checkNotNull(Stage::class.java.classLoader.getResource("catalog")).toURI())
  for (file in covers.listFiles().orEmpty().filter { it.extension == "jpg" }) {
    val image = Image.makeFromEncoded(file.readBytes())
    val url = "$AssetsUrl${CoversPath.removePrefix("assets/")}/${file.name}"
    data.coverAspects.record(url, image.width.toFloat() / image.height)
  }
}
