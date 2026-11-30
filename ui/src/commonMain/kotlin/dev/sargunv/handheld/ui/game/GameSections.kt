package dev.sargunv.handheld.ui.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.sargunv.handheld.data.achievements.RommAchievements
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
import dev.sargunv.handheld.ui.saves.ON_THIS_DEVICE_ONLY
import dev.sargunv.handheld.ui.saves.SaveLine
import dev.sargunv.handheld.ui.saves.saveStatusLines
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The sections the Game page scrolls through, for [game], as its page's [shown] has them. A tap on
 * Saves calls [onSaveHistory], to open the game's save history.
 */
@Composable
internal fun GameSections(game: LibraryGame, shown: GameState, onSaveHistory: (Rom) -> Unit) {
  when (game) {
    is Rom -> {
      SavesSection(shown.saves) { onSaveHistory(game) }
      AboutSection(game, shown.collections.orEmpty())
      shown.achievements.read?.let { AchievementsSection(it) }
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
private fun AboutSection(rom: Rom, collections: List<String>) {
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
 * Save history page, from the menu or a tap here, which calls [onTap].
 */
@Composable
private fun SavesSection(saves: Remote<GameSaves>, onTap: () -> Unit) {
  val lines = remember(saves) { saves.read?.lines(Clock.System.now()).orEmpty() }
  Section("Saves", Modifier.testTag("game:saves"), onTap = onTap) {
    for (line in lines) {
      Field(line.state, Modifier.testTag("game:saves:line"), name = line.app, detail = line.detail)
    }
  }
}

/** Where the saves stand, one line per app, as of [now], as [saveStatusLines] puts them. */
internal fun GameSaves.lines(now: Instant): List<SaveLine> = saveStatusLines(statuses, history, now)

/** Achievements: each of the game's, and whether it's unlocked, for a game that has them. */
@Composable
private fun AchievementsSection(shown: RommAchievements) {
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
