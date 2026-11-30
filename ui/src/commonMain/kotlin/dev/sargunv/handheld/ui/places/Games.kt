package dev.sargunv.handheld.ui.places

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sargunv.handheld.data.HandheldData
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.saves.SaveState
import dev.sargunv.handheld.domain.Collection
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.CoverArt
import dev.sargunv.handheld.ui.design.CoverMark
import dev.sargunv.handheld.ui.labelled
import dev.sargunv.handheld.ui.library.progress
import dev.sargunv.handheld.ui.saves.ago
import kotlin.time.Instant

/** Each platform's name by its id, as the library last synced them. */
@Composable
internal fun rememberPlatformNames(state: AppState): Map<Long, String> {
  val library = state.data.library
  val platforms by remember(library) { library.platforms() }.collectAsState(emptyList())
  return remember(platforms) { platforms.associate { it.id to it.name } }
}

/** [game]'s platform's name from [names], or its slug while the platforms aren't known. */
internal fun platformName(game: LibraryGame, names: Map<Long, String>): String =
  names[game.platformId] ?: game.platformSlug.value

/** What [game]'s cover shows: its art, the [large] size when it's drawn big, or a made cover. */
internal fun coverArt(game: LibraryGame, platformName: String, large: Boolean = false) =
  CoverArt(
    game.title,
    game.platformSlug,
    platformName,
    (game as? Rom)?.let { if (large) it.coverLargeUrl ?: it.coverSmallUrl else it.coverSmallUrl },
  )

/** The mark [game]'s cover shows for its [status]: on the device, on its way, or failed. */
internal fun coverMark(game: LibraryGame, status: RomStatus): CoverMark? =
  when {
    game is LocalGame -> CoverMark.NotOnServer
    status is RomStatus.OnDevice -> CoverMark.OnDevice
    status is RomStatus.Queued -> CoverMark.Queued
    status is RomStatus.Downloading -> CoverMark.Downloading(status.progress)
    status is RomStatus.Failed -> CoverMark.Failed
    else -> null
  }

/**
 * [game]'s platform and its release year, as in "PlayStation 2, 2001". A local game has its
 * platform.
 */
internal fun gameFacts(game: LibraryGame, platformName: String): String =
  when (game) {
    // An ISO instant starts with its year.
    is Rom -> listOfNotNull(platformName, game.releaseDate?.toString()?.take(4))
    is LocalGame -> listOf(platformName)
  }.joinToString(", ")

/** Up to [count] of [game]'s genres, as in "Strategy, Turn-based strategy", or null for none. */
internal fun genreLine(game: LibraryGame, count: Int = 3): String? =
  (game as? Rom)?.genres?.take(count)?.joinToString(", ")?.ifEmpty { null }

/**
 * The player's [record] with a game as [now] sees it, a line each: when it was last played, as in
 * "Played 2 days ago", and its saves' state, as in "Saves synced".
 */
internal fun recordLines(record: GameRecord, now: Instant): List<String> {
  val played = record.lastPlayed?.let { "Played ${ago(it, now)}" } ?: "Never played"
  val latest = record.saves.firstOrNull()?.state
  val saves =
    when {
      !record.savesSync -> "Saves on this device only"
      latest == null -> "No saves"
      latest == SaveState.Synced -> "Saves synced"
      latest == SaveState.ServerNewer -> "Newer save on RomM"
      latest == SaveState.Conflict -> "Save conflict"
      latest == SaveState.NoFolder -> "Save on RomM only"
      latest is SaveState.NotSynced -> labelled("Saves not synced", latest.reason)
      else -> null
    }
  return listOfNotNull(played, saves)
}

/** The covers of [collection]'s newest games, for its stack, or null while they load. */
@Composable
internal fun rememberStackCovers(data: HandheldData, collection: Collection): List<CoverArt>? {
  val names by data.platformNames.collectAsStateWithLifecycle()
  val roms by
    remember(data, collection.kind, collection.id) {
        data.library.recentlyAddedInCollection(collection.kind, collection.id, STACK_COVERS)
      }
      .collectAsStateWithLifecycle(null)
  return remember(roms, names) { roms?.map { coverArt(it, platformName(it, names.orEmpty())) } }
}

private const val STACK_COVERS = 3
