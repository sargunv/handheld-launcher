package dev.sargunv.handheld.data.library

import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.platform.PlatformSlug
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ShelvesTest {
  private val statuses =
    mapOf(
      1L to RomStatus.OnDevice("/roms/one"),
      2L to RomStatus.Queued,
      3L to RomStatus.OnDevice("/roms/three"),
    )

  @Test
  fun countsAPlatformsGamesAndLeavesOutEmptyOnes() {
    val gba = Platform(1, PlatformSlug("gba"), "gba", "Game Boy Advance", 2)
    val snes = Platform(2, PlatformSlug("snes"), "snes", "Super Nintendo", 0)
    val n64 = Platform(3, PlatformSlug("n64"), "n64", "Nintendo 64", 0)
    val local =
      LocalGame("/roms/snes/Homebrew.sfc", 2, PlatformSlug("snes"), 1, Instant.DISTANT_PAST)

    assertEquals(
      listOf(
        PlatformShelf(gba, games = 2, onDevice = 1),
        PlatformShelf(snes, games = 2, onDevice = 2),
      ),
      platformShelves(
        listOf(gba, snes, n64),
        romPlatforms = mapOf(1L to 1L, 2L to 1L, 3L to 2L),
        statuses = statuses,
        localGames = listOf(local),
      ),
    )
  }

  @Test
  fun countsACollectionsGamesAndLeavesOutEmptyOnes() {
    val gba = Platform(1, PlatformSlug("gba"), "gba", "Game Boy Advance", 2)
    val snes = Platform(2, PlatformSlug("snes"), "snes", "Super Nintendo", 1)
    val n64 = Platform(3, PlatformSlug("n64"), "n64", "Nintendo 64", 0)
    val favorites = Collection(CollectionKind.Regular, 1, "Favorites", "", 3, isFavorite = true)
    val empty = Collection(CollectionKind.Smart, 1, "Empty", "", 0, isFavorite = false)

    assertEquals(
      listOf(CollectionShelf(favorites, games = 3, onDevice = 2, platforms = listOf(gba, snes))),
      collectionShelves(
        listOf(favorites, empty),
        members = mapOf((CollectionKind.Regular to 1L) to setOf(1L, 2L, 3L)),
        platforms = listOf(gba, snes, n64),
        romPlatforms = mapOf(1L to 1L, 2L to 1L, 3L to 2L),
        statuses = statuses,
      ),
    )
  }
}
