package dev.sargunv.handheld.data.cache

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.cash.sqldelight.ColumnAdapter
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.Query
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDatabaseType
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDriver
import dev.sargunv.handheld.data.cache.db.Collection as CollectionRow
import dev.sargunv.handheld.data.cache.db.Collection_rom as CollectionRomRow
import dev.sargunv.handheld.data.cache.db.Last_played
import dev.sargunv.handheld.data.cache.db.LibraryDatabase
import dev.sargunv.handheld.data.cache.db.Platform as PlatformRow
import dev.sargunv.handheld.data.cache.db.Rom as RomRow
import dev.sargunv.handheld.data.cache.db.Rom_file
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.RomFile
import dev.sargunv.handheld.domain.platform.PlatformSlug
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * The library as this device last saw it: platforms, ROMs and collections, kept in a SQLite
 * database so browsing works offline. [LibrarySync] fills it from the server.
 *
 * The flows emit the current contents, then again whenever a sync changes them.
 */
class LibraryCache
private constructor(
  private val driver: SqlDriver,
  private val queryContext: CoroutineContext,
) : AutoCloseable {
  private val database =
    LibraryDatabase(
      driver,
      collectionAdapter = CollectionRow.Adapter(kindAdapter = EnumColumnAdapter()),
      platformAdapter = PlatformRow.Adapter(slugAdapter = PlatformSlugAdapter),
      collection_romAdapter =
        CollectionRomRow.Adapter(collection_kindAdapter = EnumColumnAdapter()),
      romAdapter =
        RomRow.Adapter(
          platform_slugAdapter = PlatformSlugAdapter,
          genresAdapter = StringListAdapter,
          release_dateAdapter = InstantAdapter,
          created_atAdapter = InstantAdapter,
          screenshot_urlsAdapter = StringListAdapter,
          developersAdapter = StringListAdapter,
          publishersAdapter = StringListAdapter,
          companiesAdapter = StringListAdapter,
          franchisesAdapter = StringListAdapter,
          regionsAdapter = StringListAdapter,
        ),
      last_playedAdapter = Last_played.Adapter(last_playedAdapter = InstantAdapter),
    )
  private val queries = database.libraryQueries

  override fun close() = driver.close()

  fun platforms(): Flow<List<Platform>> =
    queries.platforms().asFlow().map { query ->
      transaction { query.awaitAsList().map { it.toDomain() } }
    }

  suspend fun platform(id: Long): Platform? = transaction {
    queries.platform(id).awaitAsOneOrNull()?.toDomain()
  }

  fun collections(): Flow<List<Collection>> =
    queries.collections().asFlow().map { query ->
      transaction { query.awaitAsList().map { it.toDomain() } }
    }

  /** The collections [romId] is in, in the order [collections] lists them. */
  suspend fun collectionsOf(romId: Long): List<Collection> = transaction {
    queries.collectionsOfRom(romId).awaitAsList().map { it.toDomain() }
  }

  /** Every ROM in the library, in title order. */
  fun allRoms(): Flow<List<Rom>> =
    queries.allRoms().asFlow().map { query ->
      transaction { withFiles(query.awaitAsList(), queries.allFiles().awaitAsList()) }
    }

  /** The ROMs on a platform, in title order. */
  fun romsOnPlatform(platformId: Long): Flow<List<Rom>> =
    queries.romsOnPlatform(platformId).asFlow().map { query ->
      transaction {
        withFiles(query.awaitAsList(), queries.filesOnPlatform(platformId).awaitAsList())
      }
    }

  /** Each ROM's platform id, by ROM id. */
  fun romPlatforms(): Flow<Map<Long, Long>> =
    queries.romPlatforms().asFlow().map { query ->
      transaction { query.awaitAsList().associate { it.id to it.platform_id } }
    }

  /** The ids of each collection's ROMs, by the collection's kind and id. */
  fun collectionRoms(): Flow<Map<Pair<CollectionKind, Long>, Set<Long>>> =
    queries.collectionRoms().asFlow().map { query ->
      transaction {
        query
          .awaitAsList()
          .groupBy({ it.collection_kind to it.collection_id }, { it.rom_id })
          .mapValues {
            it.value.toSet()
          }
      }
    }

  /** The ROMs in a collection, in title order. */
  fun romsInCollection(kind: CollectionKind, id: Long): Flow<List<Rom>> =
    queries.romsInCollection(kind, id).asFlow().map { query ->
      transaction {
        withFiles(query.awaitAsList(), queries.filesInCollection(kind, id).awaitAsList())
      }
    }

  /**
   * The ROMs the user played most recently on any device, as the server last said, latest first. It
   * doesn't know of plays on this device the server hasn't heard of; `HandheldData.recentlyPlayed`
   * adds those.
   */
  fun recentlyPlayed(limit: Int): Flow<List<Rom>> =
    queries.recentlyPlayed(limit.toLong()).asFlow().map { query ->
      transaction { romsWithFiles(query) }
    }

  /** When the user last played each ROM they've played, as the server last said, by ROM id. */
  fun lastPlayed(): Flow<Map<Long, Instant>> =
    queries.lastPlayed().asFlow().map { query ->
      transaction { query.awaitAsList().associate { it.rom_id to it.last_played } }
    }

  /** When the user last played the ROM [romId], as the server last said, or null if never. */
  fun lastPlayed(romId: Long): Flow<Instant?> =
    queries.lastPlayedOf(romId).asFlow().map { query -> transaction { query.awaitAsOneOrNull() } }

  /**
   * The ROMs on a platform the user played most recently, as the server last said, latest first.
   */
  fun recentlyPlayedOnPlatform(platformId: Long, limit: Int): Flow<List<Rom>> =
    queries.recentlyPlayedOnPlatform(platformId, limit.toLong()).asFlow().map { query ->
      transaction { romsWithFiles(query) }
    }

  /**
   * The ROMs in a collection the user played most recently, as the server last said, latest first.
   */
  fun recentlyPlayedInCollection(kind: CollectionKind, id: Long, limit: Int): Flow<List<Rom>> =
    queries.recentlyPlayedInCollection(kind, id, limit.toLong()).asFlow().map { query ->
      transaction { romsWithFiles(query) }
    }

  /** The ROMs added to the server most recently, newest first. */
  fun recentlyAdded(limit: Int): Flow<List<Rom>> =
    queries.recentlyAdded(limit.toLong()).asFlow().map { query ->
      transaction { romsWithFiles(query) }
    }

  /** The ROMs on a platform that were added to the server most recently, newest first. */
  fun recentlyAddedOnPlatform(platformId: Long, limit: Int): Flow<List<Rom>> =
    queries.recentlyAddedOnPlatform(platformId, limit.toLong()).asFlow().map { query ->
      transaction { romsWithFiles(query) }
    }

  /** The ROMs in a collection that were added to the server most recently, newest first. */
  fun recentlyAddedInCollection(kind: CollectionKind, id: Long, limit: Int): Flow<List<Rom>> =
    queries.recentlyAddedInCollection(kind, id, limit.toLong()).asFlow().map { query ->
      transaction { romsWithFiles(query) }
    }

  /** The ROMs with [ids] the library has, in the order of [ids]. */
  suspend fun roms(ids: List<Long>): List<Rom> = transaction {
    // In chunks, within SQLite's limit on a statement's parameters.
    val found =
      ids
        .distinct()
        .chunked(500)
        .flatMap { romsWithFiles(queries.romsWithIds(it)) }
        .associateBy {
          it.id
        }
    ids.mapNotNull(found::get)
  }

  /** Each ROM's id, title and sort key, which a search matches against. */
  internal fun titles(): Flow<List<RomTitle>> =
    queries.romTitles().asFlow().map { query ->
      transaction { query.awaitAsList().map { RomTitle(it.id, it.title, it.sort_key) } }
    }

  suspend fun rom(id: Long): Rom? = transaction {
    queries
      .rom(id)
      .awaitAsOneOrNull()
      ?.toDomain(queries.filesOfRom(id).awaitAsList().map { it.toDomain() })
  }

  internal suspend fun romCount(): Long = transaction { queries.romCount().awaitAsOne() }

  internal suspend fun replacePlatforms(platforms: List<Platform>) = transaction {
    queries.deletePlatforms()
    for (platform in platforms) {
      queries.insertPlatform(
        PlatformRow(
          id = platform.id,
          slug = platform.slug,
          fs_slug = platform.fsSlug,
          name = platform.name,
          rom_count = platform.romCount.toLong(),
          art_url = platform.artUrl,
        ),
      )
    }
  }

  internal suspend fun upsertRoms(roms: List<Rom>) = transaction {
    for (rom in roms) {
      queries.upsertRom(rom.toRow())
      queries.deleteFilesOfRom(rom.id)
      for (file in rom.files) {
        queries.insertFile(
          Rom_file(
            id = file.id,
            rom_id = rom.id,
            file_name = file.fileName,
            size_bytes = file.sizeBytes,
            crc_hash = file.crcHash,
            md5_hash = file.md5Hash,
            sha1_hash = file.sha1Hash,
            chd_sha1_hash = file.chdSha1Hash,
          ),
        )
      }
    }
  }

  internal suspend fun romIds(): Set<Long> = transaction { queries.romIds().awaitAsList().toSet() }

  /** Removes the ROMs whose ids aren't in [ids]. */
  internal suspend fun retainRoms(ids: Set<Long>) = transaction {
    for (id in queries.romIds().awaitAsList().filterNot { it in ids }) {
      queries.deleteRom(id)
      queries.deleteFilesOfRom(id)
    }
  }

  internal suspend fun replaceCollections(collections: List<Pair<Collection, List<Long>>>) =
    transaction {
      queries.deleteCollections()
      queries.deleteCollectionRoms()
      for ((collection, romIds) in collections) {
        queries.insertCollection(
          CollectionRow(
            kind = collection.kind,
            id = collection.id,
            name = collection.name,
            description = collection.description,
            rom_count = collection.romCount.toLong(),
            is_favorite = collection.isFavorite,
          ),
        )
        for (romId in romIds) {
          queries.insertCollectionRom(CollectionRomRow(collection.kind, collection.id, romId))
        }
      }
    }

  /** Replaces when the user last played each ROM with [lastPlayed], ROM ids to times. */
  internal suspend fun replaceLastPlayed(lastPlayed: Map<Long, Instant>) = transaction {
    queries.deleteLastPlayed()
    for ((romId, time) in lastPlayed) queries.insertLastPlayed(Last_played(romId, time))
  }

  internal suspend fun syncValue(key: String): String? = transaction {
    queries.syncValue(key).awaitAsOneOrNull()
  }

  internal suspend fun setSyncValue(key: String, value: String) = transaction {
    queries.setSyncValue(key, value)
  }

  /** Empties the cache. */
  internal suspend fun clear() = transaction {
    queries.deletePlatforms()
    queries.deleteAllRoms()
    queries.deleteAllFiles()
    queries.deleteCollections()
    queries.deleteCollectionRoms()
    queries.deleteLastPlayed()
    queries.deleteSyncState()
  }

  /** The ROMs [query] selects, with their files. */
  private suspend fun romsWithFiles(query: Query<RomRow>): List<Rom> {
    val roms = query.awaitAsList()
    return withFiles(roms, queries.filesOfRoms(roms.map { it.id }).awaitAsList())
  }

  /** Runs [block] in a transaction, so it sees or makes one consistent state. */
  private suspend fun <T> transaction(block: suspend () -> T): T =
    withContext(queryContext) { database.transactionWithResult { block() } }

  companion object {
    /**
     * Opens the cache in the SQLite database at [path], creating it when it doesn't exist, or in
     * memory when [path] is null.
     *
     * @param queryContext where queries run, since the driver blocks the thread it runs on.
     */
    fun open(path: String?, queryContext: CoroutineContext = Dispatchers.IO): LibraryCache {
      val driver =
        AndroidxSqliteDriver(
          // The JVM has no SQLite of its own.
          driver = BundledSQLiteDriver(),
          databaseType =
            if (path == null) AndroidxSqliteDatabaseType.Memory
            else AndroidxSqliteDatabaseType.File(path),
          schema = CacheSchema,
        )
      return LibraryCache(driver, queryContext)
    }
  }
}

private fun withFiles(roms: List<RomRow>, files: List<Rom_file>): List<Rom> {
  val filesByRom = files.groupBy({ it.rom_id }) { it.toDomain() }
  return roms.map { it.toDomain(filesByRom[it.id].orEmpty()) }
}

private fun Rom_file.toDomain() =
  RomFile(id, file_name, size_bytes, crc_hash, md5_hash, sha1_hash, chd_sha1_hash)

private fun PlatformRow.toDomain() = Platform(id, slug, fs_slug, name, rom_count.toInt(), art_url)

private fun CollectionRow.toDomain() =
  Collection(kind, id, name, description, rom_count.toInt(), is_favorite)

private fun RomRow.toDomain(files: List<RomFile>) =
  Rom(
    id = id,
    platformId = platform_id,
    platformSlug = platform_slug,
    title = title,
    sortKey = sort_key,
    fileName = file_name,
    sizeBytes = size_bytes,
    summary = summary,
    genres = genres,
    releaseDate = release_date,
    coverSmallUrl = cover_small_url,
    coverLargeUrl = cover_large_url,
    files = files,
    addedAt = created_at,
    screenshotUrls = screenshot_urls,
    manualUrl = manual_url,
    developers = developers,
    publishers = publishers,
    companies = companies,
    franchises = franchises,
    regions = regions,
    playerCount = player_count,
  )

private fun Rom.toRow() =
  RomRow(
    id = id,
    platform_id = platformId,
    platform_slug = platformSlug,
    title = title,
    sort_key = sortKey,
    file_name = fileName,
    size_bytes = sizeBytes,
    summary = summary,
    genres = genres,
    release_date = releaseDate,
    cover_small_url = coverSmallUrl,
    cover_large_url = coverLargeUrl,
    created_at = addedAt,
    screenshot_urls = screenshotUrls,
    manual_url = manualUrl,
    developers = developers,
    publishers = publishers,
    companies = companies,
    franchises = franchises,
    regions = regions,
    player_count = playerCount,
  )

/**
 * Stores a list of strings in one column, separated by a control character that names don't hold.
 */
private object StringListAdapter : ColumnAdapter<List<String>, String> {
  private const val SEPARATOR = '\u001F'

  override fun decode(databaseValue: String) =
    if (databaseValue.isEmpty()) emptyList() else databaseValue.split(SEPARATOR)

  override fun encode(value: List<String>) = value.joinToString(SEPARATOR.toString())
}

private object PlatformSlugAdapter : ColumnAdapter<PlatformSlug, String> {
  override fun decode(databaseValue: String) = PlatformSlug(databaseValue)

  override fun encode(value: PlatformSlug) = value.value
}

/** Stores an instant as milliseconds since the epoch. */
private object InstantAdapter : ColumnAdapter<Instant, Long> {
  override fun decode(databaseValue: Long) = Instant.fromEpochMilliseconds(databaseValue)

  override fun encode(value: Instant) = value.toEpochMilliseconds()
}

/** A ROM's id and the titles a search matches against. */
internal data class RomTitle(val id: Long, val title: String, val sortKey: String)

/**
 * The cache's schema, at [VERSION]. Since it only holds what the server has, a database of another
 * version is emptied and made again rather than migrated, and the next sync fills it. Bump
 * [VERSION] with every change to `Library.sq`.
 */
private object CacheSchema : SqlSchema<QueryResult.AsyncValue<Unit>> {
  private const val VERSION = 3L

  override val version = VERSION

  override fun create(driver: SqlDriver) = LibraryDatabase.Schema.create(driver)

  override fun migrate(
    driver: SqlDriver,
    oldVersion: Long,
    newVersion: Long,
    vararg callbacks: AfterVersion,
  ) = QueryResult.AsyncValue {
    val tables =
      driver
        .executeQuery(
          identifier = null,
          sql = "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'",
          mapper = { cursor ->
            QueryResult.AsyncValue {
              buildList { while (cursor.next().await()) add(cursor.getString(0)!!) }
            }
          },
          parameters = 0,
        )
        .await()
    // Dropping a table drops its indexes.
    for (table in tables) driver.execute(null, "DROP TABLE \"$table\"", 0).await()
    LibraryDatabase.Schema.create(driver).await()
  }
}
