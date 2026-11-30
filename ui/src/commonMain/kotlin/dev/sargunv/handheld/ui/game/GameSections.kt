package dev.sargunv.handheld.ui.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.achievements.RommAchievements
import dev.sargunv.handheld.data.achievements.achievements
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.data.saves.SaveHistory
import dev.sargunv.handheld.data.saves.SaveStatus
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Fact
import dev.sargunv.handheld.ui.design.FactCard
import dev.sargunv.handheld.ui.design.FactList
import dev.sargunv.handheld.ui.design.Field
import dev.sargunv.handheld.ui.design.InfoRow
import dev.sargunv.handheld.ui.design.Section
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.Thumbnail
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.saves.ON_THIS_DEVICE_ONLY
import dev.sargunv.handheld.ui.saves.SaveLine
import dev.sargunv.handheld.ui.saves.saveStatusLines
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
      SavesSection(state, game)
      AboutSection(state, game)
      AchievementsSection(state, game)
    }
    is LocalGame ->
      Section("Saves") {
        InfoRow(
          ON_THIS_DEVICE_ONLY,
          Modifier.testTag("game:saves-local"),
          detail = "Until the game is on your server",
        )
      }
  }
}

/**
 * The game's catalogue card, under its cover: when it was released, its genres, who published it
 * and its regions, as far as the server knows them.
 */
@Composable
internal fun CatalogueCard(game: LibraryGame, modifier: Modifier = Modifier) {
  val rom = game as? Rom ?: return
  val facts = buildList {
    rom.releaseDate?.let { add(Fact("Released", releaseDate(it))) }
    if (rom.genres.isNotEmpty()) add(Fact("Genre", rom.genres.take(2).joinToString(", ")))
    (rom.publishers.firstOrNull() ?: rom.companies.firstOrNull())?.let {
      add(Fact("Publisher", it))
    }
    if (rom.regions.isNotEmpty()) add(Fact("Region", rom.regions.joinToString(", ")))
  }
  if (facts.isNotEmpty()) FactCard(facts, modifier.testTag("game:catalogue"))
}

/**
 * About: the full summary, then who made the game, the players, its series and the collections it's
 * in, as far as the server knows them. The catalogue card under the cover has the rest.
 */
@Composable
private fun AboutSection(state: AppState, rom: Rom) {
  val collections by
    produceState(emptyList<String>(), rom.id) {
      value = state.data.library.collectionsOf(rom.id).map { it.name }
    }
  val facts = buildList {
    // The metadata often names companies without saying which made the game and which published it.
    if (rom.developers.isEmpty() && rom.publishers.isEmpty()) {
      if (rom.companies.size > 1) add(Fact("Companies", rom.companies.joinToString(", ")))
    } else if (rom.developers.isNotEmpty()) {
      add(Fact("Developer", rom.developers.joinToString(", ")))
    }
    rom.playerCount?.let { add(Fact("Players", it)) }
    if (rom.franchises.isNotEmpty()) add(Fact("Series", rom.franchises.joinToString(", ")))
    if (collections.isNotEmpty()) {
      add(Fact("Collections", collections.joinToString(", "), tag = "game:collections"))
    }
  }
  Section("About") {
    val summary = rom.summary?.ifBlank { null }
    if (summary != null) Text(summary, role = TextRole.Body)
    if (facts.isNotEmpty()) FactList(facts)
    if (summary == null && facts.isEmpty())
      Text("No details on your server", role = TextRole.Body, quiet = true)
  }
}

/** A release date in words, such as "19 Jul 2001". */
private fun releaseDate(at: Instant): String =
  java.time.Instant.ofEpochMilli(at.toEpochMilliseconds())
    .atOffset(ZoneOffset.UTC)
    .format(ReleaseDateFormat)

private val ReleaseDateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/**
 * Saves: where the game's saves stand, one line per app it has saves of, which answers whether the
 * player's progress is safe and up to date, and where they last played. Earlier versions are on the
 * Save history page, from the menu.
 */
@Composable
private fun SavesSection(state: AppState, rom: Rom) {
  Section("Saves", Modifier.testTag("game:saves")) {
    for (line in rememberSaveStatusLines(state, rom)) {
      Field(line.state, Modifier.testTag("game:saves:line"), name = line.app, detail = line.detail)
    }
  }
}

/** [rom]'s save status lines, as [saveStatusLines] puts them. */
@Composable
private fun rememberSaveStatusLines(state: AppState, rom: Rom): List<SaveLine> {
  val saves = rememberSaves(state, rom)
  val now = remember(saves) { Clock.System.now() }
  return saveStatusLines(saves.statuses, saves.history, now)
}

/**
 * Where [rom]'s saves stand: [statuses], their records on this device, and [history], what RomM and
 * the history hold, or null while it loads or while signed out.
 */
@Immutable internal data class GameSaves(val statuses: List<SaveStatus>, val history: SaveHistory?)

/**
 * [rom]'s saves, which load again whenever a record changes, as after a sync or a restore, and as a
 * play starts and once it's over, since a play may sync them. What loaded last shows until then.
 */
@Composable
internal fun rememberSaves(state: AppState, rom: Rom): GameSaves {
  val record by remember(rom.key) { state.data.record(rom.key) }.collectAsState(null)
  val playing = rom.key in state.data.adopter.unfinished.collectAsState().value
  val sync by state.data.saveSync.collectAsState()
  var history by remember(rom) { mutableStateOf<SaveHistory?>(null) }
  LaunchedEffect(rom, sync, playing, record) { history = sync?.history(rom.id) }
  return GameSaves(record?.saves.orEmpty(), history)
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
internal suspend fun loadAchievements(state: AppState, romId: Long): RommAchievements? =
  try {
    state.data.romm.account?.client?.achievements(romId)
  } catch (e: RommException) {
    log.w(e) { "Reading the achievements of ROM $romId failed" }
    null
  }

private val log = Logger.withTag("GameSections")
