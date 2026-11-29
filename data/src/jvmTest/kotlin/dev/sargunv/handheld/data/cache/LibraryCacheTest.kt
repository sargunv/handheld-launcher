package dev.sargunv.handheld.data.cache

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.RomFile
import dev.sargunv.handheld.domain.platform.PlatformSlug
import java.io.File
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class LibraryCacheTest {
  private val cache = LibraryCache.open(path = null, queryContext = EmptyCoroutineContext)

  @AfterTest fun cleanUp() = cache.close()

  private fun rom(
    id: Long,
    title: String,
    platformId: Long = 1,
    files: List<RomFile> = listOf(RomFile(id * 10, "$title.bin", 100)),
    addedAt: Instant = Instant.parse("2024-06-01T00:00:00Z"),
  ) =
    Rom(
      id = id,
      platformId = platformId,
      platformSlug = PlatformSlug("p$platformId"),
      title = title,
      sortKey = title.lowercase().removePrefix("the "),
      fileName = "$title (USA).bin",
      sizeBytes = files.sumOf { it.sizeBytes },
      summary = null,
      genres = listOf("Platform", "Adventure"),
      releaseDate = Instant.fromEpochMilliseconds(1_000_000_000_000),
      coverSmallUrl = "https://romm.test/small/$id.png",
      coverLargeUrl = null,
      files = files,
      addedAt = addedAt,
      screenshotUrls =
        listOf("https://romm.test/shots/$id/0.jpg", "https://romm.test/shots/$id/1.jpg"),
      manualUrl = "https://romm.test/manual/$id.pdf",
      developers = listOf("Racjin"),
      publishers = listOf("Square Enix"),
      companies = listOf("Racjin", "Square Enix"),
      franchises = listOf("Series"),
      regions = listOf("USA", "Europe"),
      playerCount = "1-4",
    )

  @Test
  fun readsBackWhatItStored() = runTest {
    val discs =
      listOf(
        RomFile(20, "Disc Game (Disc 2).chd", 200),
        RomFile(21, "Disc Game (Disc 1).chd", 100, "0000abcd", "md5", "sha1"),
        RomFile(22, "readme.txt", 1),
      )
    val roms =
      listOf(
        rom(1, "Zeta"),
        rom(2, "Disc Game", files = discs),
        rom(3, "The Alpha"),
        rom(4, "Other", 2),
      )
    cache.replacePlatforms(
      listOf(
        Platform(1, PlatformSlug("p1"), "p1", "Platform One", 3),
        Platform(2, PlatformSlug("p2"), "p2", "Another", 1),
      ),
    )
    cache.upsertRoms(roms)

    assertEquals(listOf("Another", "Platform One"), cache.platforms().first().map { it.name })
    val shelf = cache.romsOnPlatform(1).first()
    assertEquals(listOf("The Alpha", "Disc Game", "Zeta"), shelf.map { it.title })
    assertEquals(
      listOf("Disc Game (Disc 1).chd", "Disc Game (Disc 2).chd", "readme.txt"),
      shelf[1].files.map { it.fileName },
    )
    val all = cache.allRoms().first()
    assertEquals(listOf("The Alpha", "Disc Game", "Other", "Zeta"), all.map { it.title })
    assertEquals(shelf[1], all[1])
    assertEquals(roms[1].copy(files = discs.sortedBy { it.fileName }), cache.rom(2))
    assertEquals(roms[0], cache.rom(1))
    assertNull(cache.rom(99))
    assertEquals(4, cache.romCount())
    assertEquals(mapOf(1L to 1L, 2L to 1L, 3L to 1L, 4L to 2L), cache.romPlatforms().first())
  }

  @Test
  fun replacesARomsFilesOnUpdate() = runTest {
    cache.upsertRoms(listOf(rom(1, "Game")))
    val updated = rom(1, "Game: Remastered", files = listOf(RomFile(11, "new.bin", 5)))
    cache.upsertRoms(listOf(updated))

    assertEquals(updated, cache.rom(1))
    assertEquals(1, cache.romCount())
  }

  @Test
  fun movesAFileToAnotherRom() = runTest {
    cache.upsertRoms(listOf(rom(1, "One"), rom(2, "Two")))
    val moved = RomFile(10, "One.bin", 100)
    cache.upsertRoms(listOf(rom(2, "Two", files = listOf(moved))))

    assertEquals(emptyList(), cache.rom(1)!!.files)
    assertEquals(listOf(moved), cache.rom(2)!!.files)
  }

  @Test
  fun forgetsRemovedRoms() = runTest {
    cache.upsertRoms(listOf(rom(1, "Keep"), rom(2, "Drop"), rom(3, "Also Drop")))
    cache.retainRoms(setOf(1))

    assertEquals(listOf("Keep"), cache.romsOnPlatform(1).first().map { it.title })
    assertNull(cache.rom(2))
    assertNull(cache.rom(3))
  }

  @Test
  fun storesCollections() = runTest {
    cache.upsertRoms(listOf(rom(1, "One"), rom(2, "Two"), rom(3, "Three")))
    cache.replaceCollections(
      listOf(
        Collection(CollectionKind.Regular, 1, "Couch", "", 2, isFavorite = false) to listOf(3L, 1L),
        Collection(CollectionKind.Regular, 2, "Favorites", "", 1, isFavorite = true) to listOf(2L),
        Collection(CollectionKind.Smart, 1, "Adventures", "", 3, isFavorite = false) to
          listOf(1L, 2L, 3L, 99L),
      ),
    )

    assertEquals(
      listOf("Favorites", "Adventures", "Couch"),
      cache.collections().first().map { it.name },
    )
    assertEquals(
      listOf("One", "Three"),
      cache.romsInCollection(CollectionKind.Regular, 1).first().map { it.title },
    )
    assertEquals(
      listOf("One", "Three", "Two"),
      cache.romsInCollection(CollectionKind.Smart, 1).first().map { it.title },
    )
    assertEquals(
      listOf(1L),
      cache.romsInCollection(CollectionKind.Smart, 1).first().first().files.map { it.id / 10 },
    )
    assertEquals(listOf("Adventures", "Couch"), cache.collectionsOf(1).map { it.name })
    // Each collection's games, leaving out the ones the cache doesn't hold.
    assertEquals(
      mapOf(
        (CollectionKind.Regular to 1L) to setOf(1L, 3L),
        (CollectionKind.Regular to 2L) to setOf(2L),
        (CollectionKind.Smart to 1L) to setOf(1L, 2L, 3L),
      ),
      cache.collectionRoms().first(),
    )

    cache.replaceCollections(emptyList())
    assertEquals(emptyList(), cache.collections().first())
    assertEquals(emptyList(), cache.romsInCollection(CollectionKind.Regular, 1).first())
  }

  @Test
  fun listsTheRecentlyAddedNewestFirst() = runTest {
    cache.upsertRoms(
      listOf(
        rom(1, "Old", addedAt = Instant.parse("2024-01-01T00:00:00Z")),
        rom(2, "Newest", addedAt = Instant.parse("2024-03-01T00:00:00Z")),
        rom(3, "Middle", addedAt = Instant.parse("2024-02-01T00:00:00Z")),
      ),
    )

    assertEquals(listOf("Newest", "Middle"), cache.recentlyAdded(2).first().map { it.title })
    assertEquals(listOf(2L), cache.recentlyAdded(1).first().single().files.map { it.id / 10 })
  }

  @Test
  fun listsTheRecentlyPlayedLatestFirst() = runTest {
    cache.upsertRoms(listOf(rom(1, "One"), rom(2, "Two"), rom(3, "Three")))
    cache.replaceLastPlayed(
      mapOf(
        1L to Instant.parse("2025-01-01T00:00:00Z"),
        3L to Instant.parse("2025-03-01T00:00:00Z"),
        // A ROM the cache doesn't have yet stays off the list.
        99L to Instant.parse("2025-04-01T00:00:00Z"),
      ),
    )
    assertEquals(listOf("Three", "One"), cache.recentlyPlayed(10).first().map { it.title })

    cache.replaceLastPlayed(mapOf(2L to Instant.parse("2025-05-01T00:00:00Z")))
    assertEquals(listOf("Two"), cache.recentlyPlayed(10).first().map { it.title })
  }

  @Test
  fun emitsAgainWhenTheLibraryChanges() = runTest {
    cache.upsertRoms(listOf(rom(1, "First")))
    val shelves = Channel<List<String>>(Channel.UNLIMITED)
    val collecting = launch {
      cache.romsOnPlatform(1).collect { shelves.send(it.map { rom -> rom.title }) }
    }

    assertEquals(listOf("First"), shelves.receive())
    cache.upsertRoms(listOf(rom(2, "Second")))
    assertEquals(listOf("First", "Second"), shelves.receive())
    collecting.cancel()
  }

  @Test
  fun clearsEverything() = runTest {
    cache.replacePlatforms(listOf(Platform(1, PlatformSlug("p1"), "p1", "One", 1)))
    cache.upsertRoms(listOf(rom(1, "Game")))
    cache.replaceLastPlayed(mapOf(1L to Instant.parse("2025-01-01T00:00:00Z")))
    cache.setSyncValue("key", "value")
    cache.clear()

    assertEquals(emptyList(), cache.platforms().first())
    assertEquals(0, cache.romCount())
    assertEquals(emptyList(), cache.recentlyPlayed(10).first())
    assertNull(cache.syncValue("key"))
  }

  @Test
  fun startsOverFromACacheOfAnotherSchema() = runTest {
    val file = File.createTempFile("library", ".db").apply { deleteOnExit() }
    BundledSQLiteDriver().open(file.path).use { old ->
      old.execSQL("CREATE TABLE rom (id INTEGER NOT NULL PRIMARY KEY, title TEXT NOT NULL)")
      old.execSQL("INSERT INTO rom VALUES (1, 'Old')")
      old.execSQL("PRAGMA user_version = 1")
    }

    LibraryCache.open(file.path, EmptyCoroutineContext).use { reopened ->
      assertEquals(0, reopened.romCount())
      reopened.upsertRoms(listOf(rom(1, "New")))
      assertEquals("New", reopened.rom(1)?.title)
    }
  }
}
