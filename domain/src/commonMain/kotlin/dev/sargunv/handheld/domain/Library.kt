package dev.sargunv.handheld.domain

import dev.sargunv.handheld.domain.launch.CollectionId
import dev.sargunv.handheld.domain.platform.PlatformSlug
import kotlin.time.Instant

/** A platform on the RomM server, such as a console. Its shelf holds its ROMs. */
data class Platform(
  /** RomM's id for the platform. */
  val id: Long,
  val slug: PlatformSlug,
  /** The name of the platform's folder in the server's library. */
  val fsSlug: String,
  /** The name to show, which honors a custom name set on the server. */
  val name: String,
  val romCount: Int,
  /** A picture of the platform's hardware that the server keeps, or null for none. */
  val artUrl: String? = null,
)

/**
 * A game the library lists: a [Rom] on the server, or a [LocalGame], a file on the device that
 * matches none of the server's games.
 */
sealed interface LibraryGame {
  val key: GameKey
  val platformId: Long
  val platformSlug: PlatformSlug
  val title: String
  /** What the library sorts the game by. */
  val sortKey: String
  val sizeBytes: Long
  /**
   * When the game came to the library: added to the server, or for a local game, its file's last
   * change.
   */
  val addedAt: Instant
}

/**
 * A file in a platform's folder on the device that matches none of the server's games, by name or
 * by content, such as a game the player copied in that the server doesn't have. It plays like a
 * game from the server, but has no cover, and its saves don't sync, since RomM files saves by ROM.
 * Once a scan matches the file to a ROM, such as after the server gains the game, it's that ROM.
 */
data class LocalGame(
  /** The file's path, which identifies the game. */
  val path: String,
  /** The platform whose folder holds the file. */
  override val platformId: Long,
  override val platformSlug: PlatformSlug,
  /** The size of its file, or of all the files of a disc set. */
  override val sizeBytes: Long,
  /** When the file last changed. */
  override val addedAt: Instant,
  /** The other files of a disc set, which its sheet lists, by path. */
  val otherFiles: List<String> = emptyList(),
) : LibraryGame {
  override val key: GameKey
    get() = GameKey.Local(path)

  val fileName: String
    get() = path.substringAfterLast('/')

  /** The file's name without its extension. */
  override val title: String
    get() = fileName.substringBeforeLast('.').ifEmpty { fileName }

  override val sortKey: String
    get() = title.lowercase()
}

/** A ROM in the library: one game on one platform, made of one or more files. */
data class Rom(
  /** RomM's id for the ROM. */
  val id: Long,
  override val platformId: Long,
  override val platformSlug: PlatformSlug,
  /** The matched title, or the file name without tags when the server matched nothing. */
  override val title: String,
  /** RomM's natural-sort key for the title. */
  override val sortKey: String,
  /** The name of the ROM's file or folder on the server. */
  val fileName: String,
  /** The total size of the ROM's files. */
  override val sizeBytes: Long,
  val summary: String?,
  val genres: List<String>,
  val releaseDate: Instant?,
  /**
   * The absolute URL of the server's cover art, at its full size, or null when it has none. It's
   * the one picture of the cover everywhere, so a cover loaded once is loaded for every screen.
   */
  val coverUrl: String?,
  val files: List<RomFile>,
  /** When the ROM was added to the server. */
  override val addedAt: Instant,
  /** Absolute URLs of the screenshots the server keeps, in its order. */
  val screenshotUrls: List<String> = emptyList(),
  /** The absolute URL of the manual the server keeps, a PDF, or null when it has none. */
  val manualUrl: String? = null,
  val developers: List<String> = emptyList(),
  val publishers: List<String> = emptyList(),
  /**
   * Every company the metadata names, developers and publishers together. The sources often don't
   * say which company did what, so [developers] and [publishers] can be empty when this isn't.
   */
  val companies: List<String> = emptyList(),
  /** The series the game belongs to, such as `Castlevania`. */
  val franchises: List<String> = emptyList(),
  /** The regions of the ROM's release, such as `USA`, from its file name or its metadata. */
  val regions: List<String> = emptyList(),
  /** How many can play, as the metadata says it, such as `1` or `1-4`, or null when unknown. */
  val playerCount: String? = null,
) : LibraryGame {
  override val key: GameKey
    get() = GameKey.Romm(id)
}

/** One file of a [Rom]. */
data class RomFile(
  /** RomM's id for the file. */
  val id: Long,
  val fileName: String,
  val sizeBytes: Long,
  /**
   * RomM's hashes of the file, in lowercase hex, or null when it has none. For an archive such as a
   * zip, they're of what the archive holds, not of the archive itself.
   */
  val crcHash: String? = null,
  val md5Hash: String? = null,
  val sha1Hash: String? = null,
  /** The SHA-1 a CHD's header records for the disc it holds. */
  val chdSha1Hash: String? = null,
)

/** A collection of ROMs on the server. Its shelf holds its member ROMs. */
data class Collection(
  val kind: CollectionKind,
  /** RomM's id for the collection, unique within its [kind]. */
  val id: Long,
  val name: String,
  val description: String,
  val romCount: Int,
  /** Whether this is the user's favorites collection, which lists first. */
  val isFavorite: Boolean,
) {
  /** The collection as launch rules name it. */
  val launchId: CollectionId
    get() = CollectionId("${kind.name.lowercase()}:$id")
}

enum class CollectionKind {
  /** A collection whose ROMs the user picked. */
  Regular,
  /** A collection whose ROMs match a saved filter. */
  Smart,
}
