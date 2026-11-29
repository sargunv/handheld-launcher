package dev.sargunv.handheld.ui.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.achievements.RommAchievements
import dev.sargunv.handheld.data.achievements.achievements
import dev.sargunv.handheld.data.romm.RommAccount
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.data.romm.RommSave
import dev.sargunv.handheld.data.saves.KeptSave
import dev.sargunv.handheld.data.saves.SaveCopy
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.InfoRow
import dev.sargunv.handheld.ui.design.Section
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.Thumbnail
import dev.sargunv.handheld.ui.labelled
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.saves.SAVES_ON_DEVICE_ONLY
import dev.sargunv.handheld.ui.saves.ago
import dev.sargunv.handheld.ui.saves.emulatorName
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

/** The sections the Game page scrolls through, for [game]. */
@Composable
internal fun GameSections(state: AppState, game: LibraryGame) {
  when (game) {
    is Rom -> {
      AboutSection(state, game)
      SavesSection(state, game)
      AchievementsSection(state, game)
    }
    is LocalGame ->
      Section("Saves") {
        InfoRow(
          SAVES_ON_DEVICE_ONLY,
          Modifier.testTag("game:saves-local"),
          detail = "Until the game is on your server",
        )
      }
  }
}

/**
 * About: the full summary, then the release date, who made and published it, the players, the
 * regions, its series and the collections it's in, as far as the server knows them.
 */
@Composable
private fun AboutSection(state: AppState, rom: Rom) {
  val collections by
    produceState(emptyList<String>(), rom.id) {
      value = state.data.library.collectionsOf(rom.id).map { it.name }
    }
  val facts = buildList {
    rom.releaseDate?.let { add(Fact("Released", releaseDate(it))) }
    // The metadata often names companies without saying which made the game and which published it.
    if (rom.developers.isEmpty() && rom.publishers.isEmpty()) {
      if (rom.companies.isNotEmpty()) add(Fact("Companies", rom.companies.joinToString(", ")))
    } else {
      if (rom.developers.isNotEmpty()) add(Fact("Developer", rom.developers.joinToString(", ")))
      if (rom.publishers.isNotEmpty()) add(Fact("Publisher", rom.publishers.joinToString(", ")))
    }
    if (rom.genres.isNotEmpty()) add(Fact("Genres", rom.genres.joinToString(", ")))
    rom.playerCount?.let { add(Fact("Players", it)) }
    if (rom.regions.isNotEmpty()) add(Fact("Regions", rom.regions.joinToString(", ")))
    if (rom.franchises.isNotEmpty()) add(Fact("Series", rom.franchises.joinToString(", ")))
    if (collections.isNotEmpty()) {
      add(Fact("Collections", collections.joinToString(", "), tag = "game:collections"))
    }
  }
  Section("About") {
    val summary = rom.summary?.ifBlank { null }
    if (summary != null) Text(summary, role = TextRole.Body)
    if (facts.isNotEmpty()) FactList(facts)
    if (summary == null && facts.isEmpty()) Text("No details on your server", role = TextRole.Facts)
  }
}

/** A release date in words, such as "19 Jul 2001". */
private fun releaseDate(at: Instant): String =
  java.time.Instant.ofEpochMilli(at.toEpochMilliseconds())
    .atOffset(ZoneOffset.UTC)
    .format(ReleaseDateFormat)

private val ReleaseDateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** What the save history holds. */
private sealed interface SaveHistoryState {
  data object Loading : SaveHistoryState

  data class Loaded(val saves: List<ServerSave>) : SaveHistoryState

  data class Failed(val reason: String) : SaveHistoryState
}

/**
 * Saves: the game's newest saves on RomM across devices, with a count of the older ones, and the
 * copies save sync kept here. Each names its emulator only when the game has saves of more than
 * one, and then only by a name the player knows.
 */
@Composable
private fun SavesSection(state: AppState, rom: Rom) {
  // A play may sync the game's saves, so they load again as it starts and once it's over.
  val playing = rom.key in state.data.adopter.unfinished.collectAsState().value
  val history by
    produceState<SaveHistoryState>(SaveHistoryState.Loading, rom, playing) {
      val account = state.data.romm.account
      value =
        if (account == null) SaveHistoryState.Failed("Not signed in")
        else loadSaveHistory(account, rom.id)
    }
  val kept by
    produceState(emptyList<KeptSave>(), rom, playing) {
      value = state.platform.launcher.keptSaves(rom)
    }
  val now = remember(history) { Clock.System.now() }
  val server = (history as? SaveHistoryState.Loaded)?.saves.orEmpty()
  val emulators = (server.mapNotNull { it.emulator } + kept.map { it.emulator }).toSet()
  val named = { emulator: String? -> if (emulators.size > 1) emulatorName(emulator) else null }
  Section("Saves", Modifier.testTag("game:saves")) {
    when (val shown = history) {
      SaveHistoryState.Loading -> Text("Loading", role = TextRole.Facts)
      is SaveHistoryState.Failed -> Text(shown.reason, role = TextRole.Facts)
      is SaveHistoryState.Loaded ->
        if (shown.saves.isEmpty()) {
          Text("No saves on RomM", role = TextRole.Facts)
        } else {
          for (save in shown.saves.take(SHOWN_SAVES)) {
            InfoRow(save.device, value = ago(save.changedAt, now), detail = named(save.emulator))
          }
          val older = shown.saves.size - SHOWN_SAVES
          if (older > 0) {
            Text("$older older", Modifier.testTag("game:saves:older"), role = TextRole.Facts)
          }
        }
    }
    for (save in kept) {
      val from = if (save.copy == SaveCopy.Device) "This device's copy" else "RomM's copy"
      InfoRow(from, value = ago(save.keptAt, now), detail = labelled("Kept", named(save.emulator)))
    }
  }
}

/** Achievements: each of the game's, and whether it's unlocked, for a game that has them. */
@Composable
private fun AchievementsSection(state: AppState, rom: Rom) {
  val achievements by
    produceState<RommAchievements?>(null, rom.id) { value = loadAchievements(state, rom.id) }
  val shown = achievements ?: return
  Section(
    "Achievements",
    Modifier.testTag("game:achievements"),
    fact =
      if (shown.linked) "${shown.unlocked} of ${shown.total} unlocked"
      else "${shown.total} achievements",
  ) {
    for (item in shown.items) {
      InfoRow(
        item.title,
        value =
          when {
            !shown.linked -> points(item.points)
            item.unlocked -> "Unlocked"
            else -> "Locked"
          },
        detail = item.description,
        quiet = shown.linked && !item.unlocked,
        leading = { Thumbnail(item.badgeUrl) },
      )
    }
  }
}

private fun points(points: Int) = if (points == 1) "1 point" else "$points points"

/**
 * The game's achievements from RomM, or null when there are none to show or RomM is out of reach.
 * It only reads.
 */
private suspend fun loadAchievements(state: AppState, romId: Long): RommAchievements? =
  try {
    state.data.romm.account?.client?.achievements(romId)
  } catch (e: RommException) {
    log.w(e) { "Reading the achievements of ROM $romId failed" }
    null
  }

private suspend fun loadSaveHistory(account: RommAccount, romId: Long): SaveHistoryState =
  try {
    val saves = account.client.saves(romId = romId)
    SaveHistoryState.Loaded(serverSaveHistory(saves, account.credentials.deviceId))
  } catch (e: RommException) {
    log.w(e) { "Reading the save history of ROM $romId failed" }
    SaveHistoryState.Failed(labelled("Saves unavailable", e.message))
  }

/** How many of the server's saves the history lists, newest first, before counting the rest. */
private const val SHOWN_SAVES = 5

/**
 * A save on the server, as a game's save history lists it.
 *
 * @param device the device that made it: its name, [THIS_DEVICE], or [ANOTHER_DEVICE] when the
 *   server doesn't name it, as for this device's id before a reinstall.
 * @param emulator RomM's tag for the emulator it belongs to, or null when the server doesn't say.
 */
@Immutable
data class ServerSave(
  val device: String,
  val emulator: String?,
  val changedAt: Instant,
  val sizeBytes: Long,
)

/** The name that stands for this device in a save history. */
internal const val THIS_DEVICE = "This device"

/** The name that stands for a device the server doesn't name in a save history. */
internal const val ANOTHER_DEVICE = "Another device"

/**
 * The server's [saves] of one game, newest first, naming each one's device: [THIS_DEVICE] when it
 * came from [thisDevice] (the server's id for this device), else the name the server gives it, else
 * [ANOTHER_DEVICE].
 */
internal fun serverSaveHistory(saves: List<RommSave>, thisDevice: String?): List<ServerSave> =
  saves.sortedWith(compareByDescending<RommSave> { it.updatedAt }.thenByDescending { it.id }).map {
    save ->
    val origin = save.originDeviceId
    val device =
      when {
        origin == null -> null
        origin == thisDevice -> THIS_DEVICE
        else -> save.deviceSyncs.find { it.deviceId == origin }?.deviceName
      } ?: ANOTHER_DEVICE
    ServerSave(device, save.emulator, save.updatedAt, save.fileSizeBytes)
  }

private val log = Logger.withTag("GameSections")
