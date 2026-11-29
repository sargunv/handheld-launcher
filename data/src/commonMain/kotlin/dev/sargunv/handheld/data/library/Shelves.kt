package dev.sargunv.handheld.data.library

import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

/** A platform with how many games it has, local games included, and how many are on the device. */
data class PlatformShelf(val platform: Platform, val games: Int, val onDevice: Int)

/**
 * A collection with how many games it has, how many are on the device, and the [platforms] its
 * games are on, in the library's order.
 */
data class CollectionShelf(
  val collection: Collection,
  val games: Int,
  val onDevice: Int,
  val platforms: List<Platform> = emptyList(),
)

/**
 * The platforms and collections that have games, as the Library's tabs and Home's shelves list
 * them, each with its counts. A game counts as on the device once it's there, not while it's queued
 * or downloading.
 *
 * They're hot: read once from the cache in [scope], and kept up to date as long as it runs, so a
 * screen that shows later starts from them rather than from a query. Each is null until the cache
 * has been read.
 */
class LibraryShelves
internal constructor(
  library: LibraryCache,
  statuses: Flow<Map<Long, RomStatus>>,
  localGames: Flow<List<LocalGame>>,
  scope: CoroutineScope,
) {
  private val statuses = statuses.onStart { emit(emptyMap()) }
  private val localGames = localGames.onStart { emit(emptyList()) }

  /** The platforms with games, on the server or on the device, in the library's order. */
  val platforms: StateFlow<List<PlatformShelf>?> =
    combine(
        library.platforms(),
        library.romPlatforms(),
        this.statuses,
        this.localGames,
        ::platformShelves,
      )
      .distinctUntilChanged()
      .stateIn(scope, SharingStarted.Eagerly, null)

  /** The collections with games, in the library's order. */
  val collections: StateFlow<List<CollectionShelf>?> =
    combine(
        library.collections(),
        library.collectionRoms(),
        library.platforms(),
        library.romPlatforms(),
        this.statuses,
      ) { collections, members, platforms, romPlatforms, statuses ->
        collectionShelves(collections, members, platforms, romPlatforms, statuses)
      }
      .distinctUntilChanged()
      .stateIn(scope, SharingStarted.Eagerly, null)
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
 * [collections] with their counts and platforms, leaving out those with no games. [members] gives
 * each collection's ROM ids by its kind and id, [romPlatforms] each ROM's platform by its id, in
 * [platforms]' order, and [statuses] says which ROMs are on the device.
 */
internal fun collectionShelves(
  collections: List<Collection>,
  members: Map<Pair<CollectionKind, Long>, Set<Long>>,
  platforms: List<Platform>,
  romPlatforms: Map<Long, Long>,
  statuses: Map<Long, RomStatus>,
): List<CollectionShelf> =
  collections
    .map { collection ->
      val roms = members[collection.kind to collection.id].orEmpty()
      val among = roms.mapNotNullTo(mutableSetOf()) { romPlatforms[it] }
      CollectionShelf(
        collection,
        games = roms.size,
        onDevice = roms.count { statuses[it] is RomStatus.OnDevice },
        platforms = platforms.filter { it.id in among },
      )
    }
    .filter { it.games > 0 }
