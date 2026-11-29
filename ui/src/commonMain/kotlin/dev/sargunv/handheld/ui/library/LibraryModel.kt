package dev.sargunv.handheld.ui.library

import androidx.compose.runtime.Immutable
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.library.CollectionShelf
import dev.sargunv.handheld.data.library.PlatformShelf
import dev.sargunv.handheld.data.settings.LibraryFilter
import dev.sargunv.handheld.data.settings.LibraryGrid
import dev.sargunv.handheld.data.settings.LibrarySort
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.CollectionKind
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.places.gameCount
import dev.sargunv.handheld.ui.places.onDeviceCount

/**
 * [game]'s status, by [statuses] for a ROM. A local game is only on the device, so it's always
 * there.
 */
fun statusOf(game: LibraryGame, statuses: Map<Long, RomStatus>): RomStatus =
  when (game) {
    is Rom -> statuses[game.id] ?: RomStatus.NotOnDevice
    is LocalGame -> RomStatus.OnDevice(game.path)
  }

/** How far the download has got, from 0 to 1, or null while its size isn't known. */
val RomStatus.Downloading.progress: Float?
  get() = totalBytes.takeIf { it > 0 }?.let { bytesDownloaded.toFloat() / it }

/** The test tag and focus key of [game]'s cover in a grid of games. */
fun gameTag(game: LibraryGame): String =
  when (game) {
    is Rom -> "game:${game.id}"
    is LocalGame -> "game:local:${game.path}"
  }

/**
 * A platform or a collection on its Library tab, which opens a grid of its games. Inside a grid, L
 * and R move to the neighboring entries.
 */
@Immutable
sealed interface LibraryShelf {
  /** Identifies the shelf across syncs. */
  val key: String
  val title: String

  data class OfPlatform(val platform: Platform) : LibraryShelf {
    override val key = "platform:${platform.id}"
    override val title = platform.name
  }

  data class OfCollection(val collection: Collection) : LibraryShelf {
    override val key = collectionShelfKey(collection.kind, collection.id)
    override val title = collection.name
  }
}

/** The key of the collection of [kind] with [id]'s shelf. */
fun collectionShelfKey(kind: CollectionKind, id: Long) = "collection:${kind.name}:$id"

/** The grid of [shelf]'s games, which keeps its own sort and filter. */
val LibraryShelf.grid: LibraryGrid
  get() =
    when (this) {
      is LibraryShelf.OfPlatform -> LibraryGrid.OfPlatform(platform.id)
      is LibraryShelf.OfCollection -> LibraryGrid.OfCollection(collection.kind, collection.id)
    }

/** The shelf with [key], or the first shelf when none has it. */
fun List<LibraryShelf>.shelfAt(key: String?): LibraryShelf? =
  firstOrNull { it.key == key } ?: firstOrNull()

/**
 * The shelf [step] places along from the one [shelfAt] gives for [key], or null past either end.
 */
fun List<LibraryShelf>.step(key: String?, step: Int): LibraryShelf? =
  getOrNull(indexOfFirst { it.key == key }.coerceAtLeast(0) + step)

/** A shelf on its tab, with how many games it holds and how many are on this device. */
@Immutable
data class ShelfSummary(val shelf: LibraryShelf, val games: Int, val onDevice: Int) {
  /** Its counts, as its tile shows them. */
  val facts: String
    get() = shelfFacts(games, onDevice)

  /** What a screen reader says for the shelf. */
  val description: String
    get() = "${shelf.title}, ${gameCount(games)}, ${onDeviceCount(onDevice)}"
}

/** How many [games] a shelf holds and how many are [onDevice], joined as facts are. */
fun shelfFacts(games: Int, onDevice: Int): String =
  "${gameCount(games)} · ${onDeviceCount(onDevice)}"

/** The Platforms tab's shelves, from data's [shelves]: those with games, local ones included. */
fun platformSummaries(shelves: List<PlatformShelf>): List<ShelfSummary> = shelves.map {
  ShelfSummary(LibraryShelf.OfPlatform(it.platform), it.games, it.onDevice)
}

/** The Collections tab's shelves, from data's [shelves]: those with games. */
fun collectionSummaries(shelves: List<CollectionShelf>): List<ShelfSummary> = shelves.map {
  ShelfSummary(LibraryShelf.OfCollection(it.collection), it.games, it.onDevice)
}

/**
 * The platforms of [collection]'s games, in [platforms]' order, which a choice of app for the
 * collection's games is made for one at a time.
 */
fun collectionPlatforms(
  collection: Collection,
  platforms: List<Platform>,
  romPlatforms: Map<Long, Long>,
  collectionRoms: Map<Pair<CollectionKind, Long>, Set<Long>>,
): List<Platform> {
  val ids =
    collectionRoms[collection.kind to collection.id].orEmpty().mapNotNullTo(mutableSetOf()) {
      romPlatforms[it]
    }
  return platforms.filter { it.id in ids }
}

/**
 * The games the On device tab shows: those on the device or on their way. A failed download isn't
 * on its way until it's retried.
 */
fun List<Rom>.onDevice(statuses: Map<Long, RomStatus>): List<Rom> = filter {
  val status = statuses[it.id]
  status is RomStatus.OnDevice || status is RomStatus.Downloading || status == RomStatus.Queued
}

/**
 * The games [filter] keeps, in [sort]'s order. [statuses] says which ROMs are on the device; local
 * games always are. Recently added puts a local game by when its file last changed.
 */
fun <T : LibraryGame> List<T>.shown(
  filter: LibraryFilter,
  sort: LibrarySort,
  statuses: Map<Long, RomStatus>,
): List<T> {
  val kept =
    when (filter) {
      LibraryFilter.All -> this
      LibraryFilter.OnDevice -> filter { statusOf(it, statuses) is RomStatus.OnDevice }
      LibraryFilter.NotOnDevice -> filter { statusOf(it, statuses) !is RomStatus.OnDevice }
    }
  return when (sort) {
    LibrarySort.Name ->
      kept.sortedWith(compareBy<T> { it.sortKey.lowercase() }.then(sameNameOrder()))
    LibrarySort.RecentlyAdded ->
      kept.sortedWith(compareByDescending<T> { it.addedAt }.then(sameNameOrder<T>().reversed()))
  }
}

/** The order of games that sort the same otherwise: ROMs by id, then local games by path. */
private fun <T : LibraryGame> sameNameOrder(): Comparator<T> =
  compareBy({ (it as? Rom)?.id ?: Long.MAX_VALUE }, { (it as? LocalGame)?.path })

/** The letter the A–Z jump files [game] under: its sort key's first letter, or # for the rest. */
fun jumpLetter(game: LibraryGame): Char {
  val first = game.sortKey.firstOrNull()?.uppercaseChar()
  return if (first != null && first in 'A'..'Z') first else '#'
}

/** Each letter's first game in [games], in the order the letters first appear. */
fun jumpIndex(games: List<LibraryGame>): Map<Char, Int> = buildMap {
  games.forEachIndexed { index, game -> getOrPut(jumpLetter(game)) { index } }
}
