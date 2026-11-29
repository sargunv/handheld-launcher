package dev.sargunv.handheld.data.library

import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.platform.PlatformSlug
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class LibrarySearchTest {
  private val cache = LibraryCache.open(path = null, queryContext = EmptyCoroutineContext)

  @AfterTest fun cleanUp() = cache.close()

  private fun rom(id: Long, title: String) =
    Rom(
      id = id,
      platformId = 1,
      platformSlug = PlatformSlug("gba"),
      title = title,
      sortKey = title.lowercase(),
      fileName = "$title.gba",
      sizeBytes = 1,
      summary = null,
      genres = emptyList(),
      releaseDate = null,
      coverSmallUrl = null,
      coverLargeUrl = null,
      files = emptyList(),
      addedAt = Instant.parse("2025-01-01T00:00:00Z"),
    )

  private fun local(path: String) =
    LocalGame(path, 1, PlatformSlug("gba"), 1, Instant.parse("2025-01-01T00:00:00Z"))

  @Test
  fun matchesEachWordIgnoringCaseAccentsAndPunctuation() {
    val query = TitleQuery("zelda LINK")
    assertEquals(TitleQuery.WORD_START, query.rank("The Legend of Zelda: A Link to the Past"))
    assertNull(query.rank("The Legend of Zelda: Minish Cap"))
    assertEquals(TitleQuery.EXACT, TitleQuery("pokemon").rank("Pokémon"))
    assertEquals(TitleQuery.PREFIX, TitleQuery("metroid fus").rank("Metroid Fusion"))
    assertEquals(TitleQuery.ANYWHERE, TitleQuery("troid").rank("Metroid Fusion"))
    assertNull(TitleQuery("  -  ").rank("Metroid"))
  }

  @Test
  fun findsServerAndLocalGamesBestMatchFirst() = runTest {
    cache.upsertRoms(
      listOf(rom(1, "Metroid Fusion"), rom(2, "Super Metroid"), rom(3, "Kirby"), rom(4, "Metroid")),
    )
    val localGames = MutableStateFlow(listOf(local("/roms/gba/Metroid Homebrew.gba")))
    val search = LibrarySearch(cache, localGames)

    // The server's games show at once, and local games join once the device's scan knows them.
    assertEquals(
      listOf("Metroid", "Metroid Fusion", "Metroid Homebrew", "Super Metroid"),
      search.results("metroid").first { games -> games.any { it is LocalGame } }.map { it.title },
    )
    assertEquals(emptyList(), search.results(flowOf("")).first())
    assertEquals(emptyList(), search.results("zelda").first())
  }
}
