package dev.sargunv.handheld.data.library

import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart

/** A platform with how many games it has, local games included, and how many are on the device. */
data class PlatformShelf(val platform: Platform, val games: Int, val onDevice: Int)

/** A collection with how many games it has and how many are on the device. */
data class CollectionShelf(val collection: Collection, val games: Int, val onDevice: Int)

/**
 * The platforms and collections that have games, as the Library's tabs and Home's shelves list
 * them, each with its counts. A game counts as on the device once it's there, not while it's queued
 * or downloading.
 */
class LibraryShelves
internal constructor(
  private val library: LibraryCache,
  private val statuses: Flow<Map<Long, RomStatus>>,
  localGames: Flow<List<LocalGame>>,
) {
  private val localGames = localGames.onStart { emit(emptyList()) }

  /** The platforms with games, on the server or on the device, in the library's order. */
  fun platforms(): Flow<List<PlatformShelf>> =
    combine(
        library.platforms(),
        library.romPlatforms(),
        statuses.onStart { emit(emptyMap()) },
        localGames,
        ::platformShelves,
      )
      .distinctUntilChanged()

  /** The collections with games, in the library's order. */
  fun collections(): Flow<List<CollectionShelf>> =
    combine(
        library.collections(),
        library.collectionRoms(),
        statuses.onStart { emit(emptyMap()) },
        ::collectionShelves,
      )
      .distinctUntilChanged()
}

/**
 * [platforms] with their counts, leaving out those with no games. [romPlatforms] gives each ROM's
 * platform by ROM id, [statuses] says which ROMs are on the device, and each of [localGames] counts
 * for its platform, on the device.
 */
internal fun platformShelves(
  platforms: List<Platform>,
  romPlatforms: Map<Long, Long>,
  statuses: Map<Long, RomStatus>,
  localGames: List<LocalGame>,
): List<PlatformShelf> {
  val games = romPlatforms.values.groupingBy { it }.eachCount()
  val onDevice =
    statuses
      .filterValues { it is RomStatus.OnDevice }
      .keys
      .mapNotNull(romPlatforms::get)
      .groupingBy { it }
      .eachCount()
  val local = localGames.groupingBy { it.platformId }.eachCount()
  return platforms
    .map { platform ->
      val localCount = local[platform.id] ?: 0
      PlatformShelf(
        platform,
        games = (games[platform.id] ?: 0) + localCount,
        onDevice = (onDevice[platform.id] ?: 0) + localCount,
      )
    }
    .filter { it.games > 0 }
}

/**
 * [collections] with their counts, leaving out those with no games. [members] gives each
 * collection's ROM ids by its kind and id, and [statuses] says which ROMs are on the device.
 */
internal fun collectionShelves(
  collections: List<Collection>,
  members: Map<Pair<CollectionKind, Long>, Set<Long>>,
  statuses: Map<Long, RomStatus>,
): List<CollectionShelf> =
  collections
    .map { collection ->
      val roms = members[collection.kind to collection.id].orEmpty()
      CollectionShelf(
        collection,
        games = roms.size,
        onDevice = roms.count { statuses[it] is RomStatus.OnDevice },
      )
    }
    .filter { it.games > 0 }
