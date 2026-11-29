package dev.sargunv.handheld.data.settings

import dev.sargunv.handheld.data.waitFor
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.launch.LaunchChoice
import dev.sargunv.handheld.domain.launch.LaunchRules
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest

class SettingsStoreTest {
  private val dir = createTempDirectory("settings-test").toFile()

  // A directory that doesn't exist yet, as on a fresh install.
  private val file = File(dir, "config/settings.json")

  @AfterTest fun cleanUp() = check(dir.deleteRecursively())

  @Test
  fun keepsTheLatestChangeForTheNextLaunch() = runTest {
    val store = SettingsStore(file, backgroundScope)
    assertEquals(Settings(), store.settings.value)
    store.update { it.copy(closeEmulators = true) }
    store.update { it.copy(achievements = AchievementSettings(hardcore = true)) }
    val local = GameKey.Local("/storage/ROMs/ps2/Jak.iso")
    store.update { it.copy(launch = LaunchRules(mapOf(local to LaunchChoice.BuiltIn()))) }
    store.update {
      val library =
        it.library
          .copy(tab = LibraryTab.AllGames)
          .withView(LibraryGrid.OfTab(LibraryTab.AllGames), GridView(LibrarySort.RecentlyAdded))
          .withView(LibraryGrid.OfPlatform(12), GridView(filter = LibraryFilter.OnDevice))
          .withView(
            LibraryGrid.OfCollection(CollectionKind.Smart, 3),
            GridView(LibrarySort.RecentlyAdded, LibraryFilter.NotOnDevice),
          )
      it.copy(library = library)
    }

    val latest = store.settings.value
    waitFor { while (SettingsStore(file, backgroundScope).settings.value != latest) delay(10) }
  }

  @Test
  fun keepsEachGridsViewApart() {
    val platform = LibraryGrid.OfPlatform(1)
    val library = LibrarySettings().withView(platform, GridView(LibrarySort.RecentlyAdded))

    assertEquals(GridView(LibrarySort.RecentlyAdded), library.view(platform))
    assertEquals(GridView(), library.view(LibraryGrid.OfPlatform(2)))
    assertEquals(GridView(), library.view(LibraryGrid.OfTab(LibraryTab.AllGames)))
    assertEquals(LibrarySettings(), library.withView(platform, GridView()))
  }
}
