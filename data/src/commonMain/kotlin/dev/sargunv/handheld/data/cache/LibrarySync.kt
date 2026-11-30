package dev.sargunv.handheld.data.cache

import dev.sargunv.handheld.data.romm.RommClient
import dev.sargunv.handheld.data.romm.RommCollection
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.data.romm.RommPlatform
import dev.sargunv.handheld.data.romm.RommRom
import dev.sargunv.handheld.data.romm.RommRomFile
import dev.sargunv.handheld.data.romm.RommSmartCollection
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.RomFile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Refreshes a [LibraryCache] from a RomM server, for the server's user [userId]. The cache holds
 * one account's library, so a sync for another account, on this server or another, starts from an
 * empty cache.
 */
internal class LibrarySync(
  private val client: RommClient,
  private val cache: LibraryCache,
  userId: Long,
  private val pageSize: Int = 200,
  private val clock: Clock = Clock.System,
) {
  private val account = "${client.baseUrl} $userId"

  /** Whether the cache holds nothing of the account's library yet. */
  suspend fun isFirst(): Boolean = cache.syncValue(ACCOUNT_KEY) != account || cache.romCount() == 0L

  /** When a sync of the account's library last finished, or null if none has. */
  suspend fun syncedAt(): Instant? =
    if (cache.syncValue(ACCOUNT_KEY) != account) null
    else cache.syncValue(SYNCED_AT_KEY)?.let(Instant::parse)

  /**
   * Brings the cache up to date with the server. Platforms and collections are small, so they're
   * fetched whole every time. ROMs are fetched whole the first time, and afterwards only those the
   * server changed since the last sync. The server's list of ROM ids then tells which ROMs are
   * gone, and which ones the cache lacks, which are fetched one by one. When the user last played
   * each ROM is fetched whole too, since playing doesn't change a ROM.
   *
   * A sync that fails leaves the cache usable: what it wrote stays, and the next sync fetches the
   * same changes again.
   *
   * @throws RommException when a request fails.
   */
  suspend fun sync() {
    if (cache.syncValue(ACCOUNT_KEY) != account) {
      cache.clear()
      cache.setSyncValue(ACCOUNT_KEY, account)
    }
    val cursor = cache.syncValue(ROM_CURSOR_KEY)?.let(Instant::parse)

    val platforms = client.platforms().map { it.toDomain(client) }
    cache.replacePlatforms(platforms)

    var newest = cursor
    client.allRoms(cursor?.minus(CURSOR_OVERLAP), pageSize).collect { page ->
      cache.upsertRoms(page.items.map { it.toDomain(client) })
      val pageNewest = page.items.maxOf { it.updatedAt }
      newest = newest?.let { maxOf(it, pageNewest) } ?: pageNewest
    }
    val serverIds = client.romIds().toSet()
    cache.retainRoms(serverIds)
    // The server can list a ROM the walk didn't return: one the user unhid, which keeps its old
    // update time, or one that paging by offset skipped.
    for (id in serverIds - cache.romIds()) {
      val rom =
        try {
          client.rom(id)
        } catch (e: RommException.NotFound) {
          continue
        }
      cache.upsertRoms(listOf(rom.toDomain(client)))
    }

    val collections =
      client.collections().map { it.toDomain() to it.romIds } +
        client.smartCollections().map { it.toDomain() to it.romIds }
    cache.replaceCollections(collections)

    val played = buildMap {
      client.playedRoms(pageSize).collect { page ->
        for (rom in page.items) rom.romUser?.lastPlayed?.let { put(rom.id, it) }
      }
    }
    cache.replaceLastPlayed(played)

    newest?.let { cache.setSyncValue(ROM_CURSOR_KEY, it.toString()) }
    cache.setSyncValue(SYNCED_AT_KEY, clock.now().toString())
  }

  private companion object {
    const val ACCOUNT_KEY = "account"
    const val ROM_CURSOR_KEY = "rom_cursor"
    const val SYNCED_AT_KEY = "synced_at"

    /**
     * How far before the newest change already seen an incremental sync starts. A change can become
     * visible after changes with later timestamps, such as when a long scan commits, and fetching a
     * ROM twice is harmless.
     */
    val CURSOR_OVERLAP = 10.minutes
  }
}

internal fun RommPlatform.toDomain(client: RommClient) =
  Platform(
    id = id,
    slug = slug,
    fsSlug = fsSlug,
    name = displayName,
    romCount = romCount,
    artUrl = client.resolve("$PLATFORM_ART_PATH/${slug.value.lowercase()}.ico"),
  )

internal fun RommRom.toDomain(client: RommClient): Rom {
  val title = name?.takeIf { it.isNotBlank() } ?: fsNameNoTags
  return Rom(
    id = id,
    platformId = platformId,
    platformSlug = platformSlug,
    title = title,
    sortKey = nameSortKey?.takeIf { it.isNotBlank() } ?: title.lowercase(),
    fileName = fsName,
    sizeBytes = fsSizeBytes,
    summary = summary,
    genres = metadatum?.genres.orEmpty(),
    releaseDate = metadatum?.firstReleaseDate?.let(Instant::fromEpochMilliseconds),
    coverSmallUrl = coverUrl(pathCoverSmall, client),
    coverLargeUrl = coverUrl(pathCoverLarge, client),
    files = files.map { it.toDomain() },
    addedAt = createdAt,
    screenshotUrls = screenshots.filter { it.isNotBlank() }.map(client::resolve),
    manualUrl =
      pathManual
        ?.takeIf { hasManual && it.isNotBlank() }
        ?.let { client.resolve("$RESOURCES_PATH/${it.trimStart('/')}") },
    developers = metadatum?.developers.orEmpty().distinct(),
    publishers = metadatum?.publishers.orEmpty().distinct(),
    companies = metadatum?.companies.orEmpty().distinct(),
    franchises = metadatum?.franchises.orEmpty().distinct(),
    regions = regions.distinct(),
    playerCount = metadatum?.playerCount?.trim()?.ifEmpty { null },
  )
}

/**
 * Where RomM's web app keeps its pictures of each platform's hardware, by slug. They're part of the
 * app rather than the API, so a platform it has none for has a URL that fails to load, and the UI
 * draws its own.
 */
private const val PLATFORM_ART_PATH = "/assets/platforms"

/** Where RomM serves the files it keeps, such as covers, screenshots and manuals. */
private const val RESOURCES_PATH = "/assets/romm/resources"

/** The cover RomM keeps, else the metadata source's. RomM sends an empty string for none. */
private fun RommRom.coverUrl(path: String?, client: RommClient): String? =
  path?.takeIf { it.isNotBlank() }?.let(client::resolve) ?: urlCover?.takeIf { it.isNotBlank() }

internal fun RommRomFile.toDomain() =
  RomFile(
    id = id,
    fileName = fileName,
    sizeBytes = fileSizeBytes,
    crcHash = normalHash(crcHash)?.padStart(8, '0'),
    md5Hash = normalHash(md5Hash),
    sha1Hash = normalHash(sha1Hash),
    chdSha1Hash = normalHash(chdSha1Hash),
  )

/** A hash as RomM sends it, in lowercase, or null for none, which RomM may send as empty. */
private fun normalHash(hash: String?): String? = hash?.trim()?.lowercase()?.ifEmpty { null }

internal fun RommCollection.toDomain() =
  Collection(CollectionKind.Regular, id, name, description, romCount, isFavorite)

internal fun RommSmartCollection.toDomain() =
  Collection(CollectionKind.Smart, id, name, description, romCount, isFavorite = false)
