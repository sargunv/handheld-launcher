package dev.sargunv.handheld.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sargunv.handheld.data.downloads.RomStatus
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import dev.sargunv.handheld.ui.design.Field
import dev.sargunv.handheld.ui.design.LowerPage
import dev.sargunv.handheld.ui.design.PlateScope
import dev.sargunv.handheld.ui.design.PlateSlot
import dev.sargunv.handheld.ui.design.PlatformTone
import dev.sargunv.handheld.ui.design.ScreenGallery
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.TouchButton
import dev.sargunv.handheld.ui.places.AppState
import dev.sargunv.handheld.ui.places.CancelDownloadButton
import dev.sargunv.handheld.ui.places.NOT_ON_SERVER
import dev.sargunv.handheld.ui.places.ON_THIS_DEVICE
import dev.sargunv.handheld.ui.places.SERVER_PART
import dev.sargunv.handheld.ui.places.Screen
import dev.sargunv.handheld.ui.places.coverArt
import dev.sargunv.handheld.ui.saves.ON_THIS_DEVICE_ONLY
import dev.sargunv.handheld.ui.saves.ago
import dev.sargunv.handheld.ui.saves.latestSaveState
import kotlin.time.Clock

/**
 * The lower screen for a game's page: its screenshots, one large at its platform's screen shape and
 * the rest small to touch, and under them the player's history with it. Its shortcuts play it, open
 * its manual and choose the app it opens in. A game without screenshots stands its cover in their
 * place. When the page isn't the game's own, as for its save history, [playable] is false, and
 * there's no Play and its saves don't open the save history.
 */
@Composable
internal fun GameSecondary(state: AppState, key: GameKey, playable: Boolean = true) {
  val shown by gameModel(state, key).state.collectAsStateWithLifecycle()
  val current = shown.game
  if (current == null) {
    LowerPage {}
    return
  }
  val busy = state.platform.launcher.playing.collectAsState().value != null
  val screenshots = (current as? Rom)?.screenshotUrls.orEmpty()
  var screenshot by rememberSaveable(key) { mutableIntStateOf(0) }
  // In the platform's tone, as the page above is.
  PlatformTone(current.platformSlug)
  LowerPage(shortcuts = { GameShortcuts(state, current, shown.status, playable, busy) }) {
    ScreenGallery(
      screenshots,
      screenshot,
      { screenshot = it },
      coverArt(current, shown.platform),
      current.platformSlug,
      // As tall as its room allows, and no taller, so the history sits right under it.
      Modifier.fillMaxWidth().weight(1f, fill = false),
      description = { "Screenshot ${it + 1} of ${screenshots.size}" },
      tag = "game:screenshot",
    )
    Spacer(Modifier.height(Space.s))
    History(
      current,
      shown,
      // On the save history's own page, its saves don't open it again.
      onSaveHistory =
        if (playable) ({ rom -> state.navigator.push(Screen.SaveHistory(rom.id, rom.title)) })
        else null,
    )
  }
}

/**
 * The player's history with [game], in fields side by side: when they last played it, where its
 * saves stand, and its achievements, once RomM says, or for a local game, that it isn't on the
 * server. What RomM says fills the place held for it. A tap on the saves calls [onSaveHistory].
 */
@Composable
private fun History(game: LibraryGame, shown: GameState, onSaveHistory: ((Rom) -> Unit)?) {
  val record = shown.record
  val now = remember(record) { Clock.System.now() }
  // As tall as its tallest field, which RomM's slots fill.
  Row(
    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
    horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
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
        // RomM's word on the saves, once it answers; without it, the device's.
        val saves = shown.saves
        val line = remember(saves) { saves.read?.lines(now)?.firstOrNull() }
        Field(
          if (saves is Remote.Read) line?.state ?: record?.let(::latestSaveState) else null,
          wide.fillMaxHeight().testTag(SERVER_PART),
          name = line?.app?.let { "Saves, $it" } ?: "Saves",
          detail = line?.detail,
          maxLines = 2,
          holdsDetail = true,
          onTap = onSaveHistory?.let { { it(game) } },
        )
        Box(field.fillMaxHeight().testTag(SERVER_PART)) {
          shown.achievements.read?.let {
            Field(
              if (it.linked) "${it.unlocked} of ${it.total}" else "${it.total} to earn",
              name = "Achievements",
              maxLines = 1,
            )
          }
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
 * The Game page's shortcuts: first, Play, which starts the game on its page, or Download, Retry or
 * Cancel download for one not on the device, unless it isn't [playable] here; second, Open with, as
 * on a shelf; and third, Manual, for a game with one. While a game is [busy] launching or playing,
 * they wait.
 */
@Composable
private fun PlateScope.GameShortcuts(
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
          PlateSlot.First,
          "Play",
          { state.requestPlay(game.key) },
          primary = true,
          tag = "touch:play",
          enabled = !busy,
        )
      RomStatus.NotOnDevice ->
        if (rom != null) {
          TouchButton(
            PlateSlot.First,
            "Download",
            { state.data.downloads.enqueue(rom) },
            primary = true,
          )
        }
      is RomStatus.Failed ->
        if (rom != null) {
          TouchButton(
            PlateSlot.First,
            "Retry download",
            { state.data.downloads.retry(rom.id) },
            primary = true,
          )
        }
      RomStatus.Queued,
      is RomStatus.Downloading -> if (rom != null) CancelDownloadButton(state, rom)
      null -> Unit
    }
  }
  TouchButton(
    PlateSlot.Second,
    "Open with",
    { state.navigator.push(Screen.OpenWith(OpenWithScope.Game(game.key), game.title)) },
    tag = "touch:open-with",
    enabled = !busy,
  )
  if (game is Rom && game.manualUrl != null) {
    TouchButton(
      PlateSlot.Third,
      "Manual",
      { state.navigator.push(Screen.Manual(game.id, game.title)) },
      tag = "touch:manual",
      enabled = !busy,
    )
  }
}
