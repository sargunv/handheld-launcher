package dev.sargunv.handheld.data.downloads

import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.domain.Adoption
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Platform
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.domain.storage.GameLayout
import java.io.File
import java.io.IOException
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What became of a local game's file, as of the latest scan of the platforms' folders. */
sealed interface LocalGameState {
  /** The file matches none of the library's games, so it's [game]. */
  data class Local(val game: LocalGame) : LocalGameState

  /** The file is the ROM [romId]'s now, by its name or its content. */
  data class Matched(val romId: Long) : LocalGameState

  /** The file is gone, or isn't a game. */
  data object Gone : LocalGameState
}

/** The outcome of [DeviceGames.remove]. */
sealed interface Removal {
  data object Removed : Removal

  data object NotOnDevice : Removal

  /** The game's folder holds files that aren't the game's, named [names], so it stayed. */
  data class HoldsOtherFiles(val names: List<String>) : Removal

  /** Deleting failed, for [reason] if known, which may have left part of the game. */
  data class Failed(val reason: String?) : Removal
}

/**
 * The games in the platforms' folders on the [storage] targets, in the layout [GameLayout]
 * describes. A game of the library is on the device when its platform's folder holds it by the name
 * the server gives it, or holds a file of another name with its content, such as one the player
 * copied in themselves, which [ContentScanner] finds in the background. Such a file stays as it is,
 * and the game plays, syncs saves and is removed through it as through a download. A file that
 * matches none of the library's games is a local game.
 *
 * The folders are listed again, and scanned by content, when the library changes and on [rescan].
 *
 * @param storage lists the mounted storage targets, the device's own first. Finding games looks on
 *   all of them.
 * @param scope runs the scans and the removals, for as long as it's active.
 * @param scanner finds games by content and checks a match before a removal.
 * @param scanByContent runs [scanner]'s scan, or for a test, a scan it holds back.
 */
class DeviceGames
internal constructor(
  private val library: LibraryCache,
  private val storage: () -> List<StorageTarget>,
  private val scope: CoroutineScope,
  private val scanner: ContentScanner,
  private val scanByContent: suspend (List<StorageTarget>, List<Platform>, List<Rom>) -> LocalScan =
    scanner::scan,
) {
  /** @param contentCacheFile keeps what the scan for games by content read from each file. */
  constructor(
    library: LibraryCache,
    storage: () -> List<StorageTarget>,
    scope: CoroutineScope,
    contentCacheFile: File,
  ) : this(library, storage, scope, ContentScanner(contentCacheFile))

  /**
   * A listing of the platforms' folders: where each of the library's games on the device is, by ROM
   * id, with the latest scan by content, null until the first one finishes.
   */
  private class Listing(
    val platforms: List<Platform>,
    val roms: Map<Long, String>,
    val scan: LocalScan?,
  ) {
    /** Each file or folder of the library's games as the ROM it is: of several, the lowest id. */
    val adoptions: List<Adoption> =
      roms.entries.groupBy({ it.value }, { it.key }).map { (path, ids) ->
        Adoption(GameKey.Local(path), GameKey.Romm(ids.min()))
      }
  }

  private val listing = MutableStateFlow<Listing?>(null)

  /** Held while a listing is made and shown, so the one made last shows last. */
  private val listingLock = Mutex()

  /** How many listings by name have shown, under [listingLock]. */
  private var listings = 0L

  private val rescans =
    MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

  init {
    scope.launch(Dispatchers.IO) {
      combine(library.platforms(), library.allRoms(), rescans.onStart { emit(Unit) }) {
          platforms,
          roms,
          _ ->
          platforms to roms
        }
        // A newer change cancels the scan under way, which keeps what it read so far.
        .collectLatest { (platforms, roms) ->
          // The games by name show at once, before the slower scan by content.
          val listed = show(platforms, roms)
          show(platforms, roms, scanByContent(storage(), platforms, roms), listed)
        }
    }
  }

  /** The library's games on the device, by ROM id: where each one is, its file or its folder. */
  internal val onDevice: Flow<Map<Long, String>> =
    listing.filterNotNull().map { it.roms }.distinctUntilChanged()

  /**
   * Every file or folder on the device that's a game of the library, as the ROM it is, as of the
   * latest listing. A file that was a local game hands what's kept for it to that ROM.
   */
  val adoptions: Flow<List<Adoption>> =
    listing.filterNotNull().map { it.adoptions }.distinctUntilChanged()

  /**
   * Lists the platforms' folders again, for games put there or taken away, such as by a download or
   * outside the app, and scans them by content after. It returns once the listing shows.
   */
  suspend fun rescan() {
    withContext(Dispatchers.IO) { show(library.platforms().first(), library.allRoms().first()) }
    // Asked for after the listing, so a scan begun after it follows: the scan under way won't show.
    rescans.tryEmit(Unit)
  }

  /**
   * The local games: the files in the platforms' folders that match none of the library's games, by
   * name or by content, as of the latest scan.
   */
  fun localGames(): Flow<List<LocalGame>> =
    listing.mapNotNull { it?.localGames() }.distinctUntilChanged()

  /**
   * What became of the local game whose file is at [path]: still local, a game of the library now,
   * such as after the server gained it, or gone. Null until the first scan has finished.
   */
  fun localGame(path: String): Flow<LocalGameState?> =
    listing
      .map { listing ->
        val local = listing?.localGames() ?: return@map null
        local.find { it.path == path }?.let(LocalGameState::Local)
          ?: listing.adoptions
            .find { it.local.path == path }
            ?.let { LocalGameState.Matched(it.rom.romId) }
          ?: LocalGameState.Gone
      }
      .distinctUntilChanged()

  private fun Listing.localGames(): List<LocalGame>? {
    val slugs = platforms.associate { it.id to it.slug }
    return scan?.unmatched?.mapNotNull { file ->
      val slug = slugs[file.platformId] ?: return@mapNotNull null
      LocalGame(
        path = file.path,
        platformId = file.platformId,
        platformSlug = slug,
        sizeBytes = file.totalBytes,
        addedAt = Instant.fromEpochMilliseconds(file.modifiedMillis),
        otherFiles = file.otherFiles.map { it.path },
      )
    }
  }

  /**
   * Deletes [game]'s file from the device, and for a disc set, the files it lists. Only files the
   * latest scan found matching nothing, at the sizes it found, are deleted, so no other file is
   * taken for one. The sheet goes last, so a removal that fails partway leaves the game to remove
   * again.
   */
  suspend fun remove(game: LocalGame): Removal = removal {
    try {
      val unmatched = listing.value?.scan?.unmatched.orEmpty()
      val found = unmatched.find { it.path == game.path && it.totalBytes == game.sizeBytes }
      // A track another local game's sheet also lists stays, for that game.
      val shared =
        unmatched
          .filter { it.path != game.path }
          .flatMapTo(mutableSetOf()) { other -> other.otherFiles.map { it.path } + other.path }
      val parts =
        found
          ?.let {
            it.otherFiles.filter { part -> part.path !in shared } + LocalPart(it.path, it.sizeBytes)
          }
          .orEmpty()
          .map { File(it.path) to it.sizeBytes }
      val unchanged =
        parts.isNotEmpty() && parts.all { (file, size) -> file.isFile && file.length() == size }
      if (!unchanged) return@removal Removal.NotOnDevice
      for ((file, _) in parts) deleteOrThrow(file)
      Removal.Removed
    } catch (e: IOException) {
      Removal.Failed(e.message)
    } finally {
      rescan()
    }
  }

  /**
   * Deletes [rom]'s own files from the device: its file, or for a ROM of several files, its folder.
   * A folder that holds anything besides the files the server lists for the game and the playlist
   * its download wrote, such as a save an emulator keeps beside the game, stays as it is. So does
   * one that holds more files of a name than the game has.
   */
  suspend fun remove(rom: Rom): Removal = removal {
    try {
      val folder = library.platform(rom.platformId)?.fsSlug
      val path =
        folder?.let { locateByName(rom, it) }
          ?: matchedFile(rom.id)?.also {
            // A file matched by content is read again first, in case it changed since the scan.
            if (!scanner.stillMatches(it, rom)) return@removal Removal.NotOnDevice
          }
          ?: return@removal Removal.NotOnDevice
      if (path.isDirectory) {
        // A file is the game's while no more files have its name than the game has, so a stray
        // file that shares a name with one of the game's isn't taken for it.
        val expected =
          (rom.files.map { it.fileName } + playlistName(path.name)).groupingBy { it }.eachCount()
        val found = path.walk().filter { it.isFile }.groupingBy { it.name }.eachCount()
        val others = found.filter { (name, count) -> count > (expected[name] ?: 0) }.keys
        if (others.isNotEmpty()) return@removal Removal.HoldsOtherFiles(others.sorted())
        if (!path.deleteRecursively()) throw IOException("Couldn't delete all of $path")
      } else {
        deleteOrThrow(path)
      }
      Removal.Removed
    } catch (e: IOException) {
      Removal.Failed(e.message)
    } finally {
      // Even a removal that failed partway may have deleted some of the game.
      rescan()
    }
  }

  /**
   * Runs [block], a removal, in [scope], so it finishes when its caller goes away, and returns what
   * it returns.
   */
  private suspend fun removal(block: suspend CoroutineScope.() -> Removal): Removal =
    scope.async(Dispatchers.IO, block = block).await()

  /**
   * The mounted storage that holds the file or folder at [path], such as a game's, or null when
   * none does.
   */
  fun storageOf(path: String): StorageTarget? {
    val file = File(path).absoluteFile
    return storage()
      .filter { file.startsWith(File(it.root).absoluteFile) }
      .maxByOrNull { it.root.length }
  }

  /**
   * Where [rom] is on the device: in its [platformFolder] on a storage target by its server name,
   * else in the file the latest scan matched by content.
   */
  internal fun locate(rom: Rom, platformFolder: String): File? =
    locateByName(rom, platformFolder) ?: matchedFile(rom.id)

  private fun locateByName(rom: Rom, platformFolder: String): File? {
    val name = GameLayout.romName(rom) ?: return null
    return storage()
      .map { File(GameLayout.platformFolder(it.root, platformFolder), name) }
      .firstOrNull { it.exists() }
  }

  /** The file [scan] matched to the ROM [romId] by content, while it's still there. */
  private fun matchedFile(romId: Long, scan: LocalScan? = listing.value?.scan): File? =
    scan?.matched?.get(romId)?.let(::File)?.takeIf { it.isFile }

  /**
   * Lists the platforms' folders and shows what they hold, with the latest scan by content. Returns
   * which listing it is, for the scan that follows it.
   */
  private suspend fun show(platforms: List<Platform>, roms: List<Rom>): Long =
    listingLock.withLock {
      val latest = listing.value?.scan
      listing.value = Listing(platforms, locateAll(platforms, roms, latest), latest)
      ++listings
    }

  /**
   * Lists the platforms' folders again and shows what they hold with [scan], begun after the
   * [listed]th listing, unless a newer listing has shown since. That one may have found files the
   * scan read before they changed, and its own scan follows it, so an older scan never replaces it.
   */
  private suspend fun show(
    platforms: List<Platform>,
    roms: List<Rom>,
    scan: LocalScan,
    listed: Long,
  ) = listingLock.withLock {
    if (listed != listings) return@withLock
    listing.value = Listing(platforms, locateAll(platforms, roms, scan), scan)
  }

  /** Where each of [roms] is on the device, by id. Each platform's folder is listed once. */
  private fun locateAll(
    platforms: List<Platform>,
    roms: List<Rom>,
    scan: LocalScan?,
  ): Map<Long, String> {
    val targets = storage()
    val listed = platforms.map { it.fsSlug }.distinct().associateWith { entriesIn(targets, it) }
    val folders = platforms.associate { it.id to listed.getValue(it.fsSlug) }
    return buildMap {
      for (rom in roms) {
        val entries = folders[rom.platformId] ?: continue
        val name = GameLayout.romName(rom) ?: continue
        val path = entries[name] ?: matchedFile(rom.id, scan) ?: continue
        put(rom.id, path.path)
      }
    }
  }
}

/**
 * What [platformFolder] holds on the [targets], by name. Of two entries of one name, the earlier
 * target's.
 */
private fun entriesIn(targets: List<StorageTarget>, platformFolder: String): Map<String, File> =
  buildMap {
    for (target in targets) {
      for (entry in entriesOf(File(GameLayout.platformFolder(target.root, platformFolder)))) {
        getOrPut(entry.name) { entry }
      }
    }
  }

private fun deleteOrThrow(file: File) {
  if (!file.delete()) throw IOException("Couldn't delete $file")
}
