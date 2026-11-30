package dev.sargunv.handheld.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.sargunv.handheld.data.achievements.RommAchievements
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Field
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.ScreenGallery
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.Description
import dev.sargunv.handheld.ui.places.NOT_ON_SERVER
import dev.sargunv.handheld.ui.places.ON_THIS_DEVICE
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.coverArt
import dev.sargunv.handheld.ui.places.gameInMemory
import dev.sargunv.handheld.ui.places.rememberGameDescription
import dev.sargunv.handheld.ui.saves.ON_THIS_DEVICE_ONLY
import dev.sargunv.handheld.ui.saves.ago
import dev.sargunv.handheld.ui.saves.latestSaveState
import dev.sargunv.handheld.ui.saves.saveStatusLines
import kotlin.time.Clock

/**
 * The lower screen for a game's page: its screenshots, one large at its platform's screen shape and
 * the rest small to touch, and under them the player's history with it. Its shortcuts play it, open
 * its manual and choose the app it opens in. A game without screenshots stands its cover in their
 * place. When the page isn't the game's own, as for its save history, [playable] is false, and
 * there's no Play.
 */
@Composable
internal fun GameSecondary(state: AppState, screen: Screen.Game, playable: Boolean = true) {
  // What's in memory shows at once, while the game is read.
  val game by
    produceState(remember(screen.key) { state.gameInMemory(screen.key) }, screen.key) {
      value = state.data.game(screen.key) ?: value
    }
  val current = game
  if (current == null) {
    LowerPage {}
    return
  }
  val description = rememberGameDescription(state, current)
  val busy = state.platform.launcher.playing.collectAsState().value != null
  val screenshots = (current as? Rom)?.screenshotUrls.orEmpty()
  var shown by rememberSaveable(screen.key) { mutableIntStateOf(0) }
  // In the platform's tone, as the page above is.
  PlatformTone(current.platformSlug)
  LowerPage(shortcuts = { GameShortcuts(state, current, description.status, playable, busy) }) {
    ScreenGallery(
      screenshots,
      shown,
      { shown = it },
      coverArt(current, description.platform, large = true),
      current.platformSlug,
      // As tall as its room allows, and no taller, so the history sits right under it.
      Modifier.fillMaxWidth().weight(1f, fill = false),
      description = { "Screenshot ${it + 1} of ${screenshots.size}" },
      tag = "game:screenshot",
    )
    Spacer(Modifier.height(Space.s))
    History(state, current, description)
  }
}

/**
 * The player's history with [game], in fields side by side: when they last played it, where its
 * saves stand, and its achievements, once RomM says, or for a local game, that it isn't on the
 * server.
 */
@Composable
private fun History(state: AppState, game: LibraryGame, description: Description.OfGame) {
  val record = description.record
  val now = remember(record) { Clock.System.now() }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
    val field = Modifier.weight(1f)
    // The saves' line runs longest.
    val wide = Modifier.weight(1.6f)
    Field(
      record?.let { it.lastPlayed?.let { at -> ago(at, now).replaceFirstChar(Char::uppercase) } }
        ?: record?.let { "Never" },
      field,
      name = "Last played",
      maxLines = 1,
      holdsDetail = true,
    )
    when (game) {
      is Rom -> {
        // RomM's word on the saves, once it answers; until then, or offline, the device's.
        val saves = rememberSaves(state, game)
        val line =
          remember(saves) { saveStatusLines(saves.statuses, saves.history, Clock.System.now()) }
            .firstOrNull()
        Field(
          line?.state ?: record?.let(::latestSaveState),
          wide,
          name = line?.app?.let { "Saves, $it" } ?: "Saves",
          detail = line?.detail,
          maxLines = 2,
          holdsDetail = true,
        )
        val achievements by
          produceState<RommAchievements?>(null, game.id) {
            value = loadAchievements(state, game.id)
          }
        val shownAchievements = achievements
        if (shownAchievements != null) {
          Field(
            if (shownAchievements.linked) {
              "${shownAchievements.unlocked} of ${shownAchievements.total}"
            } else {
              "${shownAchievements.total} to earn"
            },
            field,
            name = "Achievements",
            maxLines = 1,
          )
        } else {
          Spacer(field)
        }
      }
      is LocalGame -> {
        Field(ON_THIS_DEVICE_ONLY, wide, name = "Saves", maxLines = 2)
        Field(
          NOT_ON_SERVER,
          field,
          name = ON_THIS_DEVICE,
          maxLines = 1,
          valueTag = "game:not-on-server",
        )
      }
    }
  }
}

/**
 * The Game page's shortcuts: Play, which starts the game on its page, or Download or Retry for one
 * not on the device, unless it isn't [playable] here; Manual, for a game with one; and Open with.
 * While a game is [busy] launching or playing, they wait.
 */
@Composable
private fun RowScope.GameShortcuts(
  state: AppState,
  game: LibraryGame,
  status: RomStatus?,
  playable: Boolean,
  busy: Boolean,
) {
  if (playable) {
    val rom = game as? Rom
    when (status) {
      is RomStatus.OnDevice ->
        TouchButton(
          "Play",
          { state.requestPlay(game.key) },
          primary = true,
          tag = "touch:play",
          enabled = !busy,
        )
      RomStatus.NotOnDevice ->
        if (rom != null) {
          TouchButton("Download", { state.data.downloads.enqueue(rom) }, primary = true)
        }
      is RomStatus.Failed ->
        if (rom != null) {
          TouchButton("Retry download", { state.data.downloads.retry(rom.id) }, primary = true)
        }
      RomStatus.Queued,
      is RomStatus.Downloading,
      null -> Unit
    }
  }
  if (game is Rom && game.manualUrl != null) {
    TouchButton(
      "Manual",
      { state.navigator.push(Screen.Manual(game.id, game.title)) },
      tag = "touch:manual",
      enabled = !busy,
    )
  }
  TouchButton(
    "Open with",
    { state.navigator.push(Screen.OpenWith(OpenWithScope.Game(game.key), game.title)) },
    tag = "touch:open-with",
    enabled = !busy,
  )
}
