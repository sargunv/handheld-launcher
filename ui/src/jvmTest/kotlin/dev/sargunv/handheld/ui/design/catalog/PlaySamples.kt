package dev.sargunv.handheld.ui.design.catalog

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.ContentScale
import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.saves.SaveOrigin
import dev.sargunv.handheld.data.saves.SaveState
import dev.sargunv.handheld.data.saves.SaveStatus
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.ui.play.AchievementItem
import dev.sargunv.handheld.ui.play.GameAchievements
import dev.sargunv.handheld.ui.play.GameOverlay
import dev.sargunv.handheld.ui.play.PlayLowerContent
import dev.sargunv.handheld.ui.play.QuickMenu
import dev.sargunv.handheld.ui.play.QuickMenuSession
import dev.sargunv.handheld.ui.play.QuickMenuState
import dev.sargunv.handheld.ui.play.SlotAction
import dev.sargunv.handheld.ui.play.StateSlot
import dev.sargunv.handheld.ui.play.StateSlotsContent
import dev.sargunv.handheld.ui.play.Toast
import dev.sargunv.handheld.ui.play.ToastState
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The samples of what shows during play: the quick menu over a game, and the lower screen. */
internal val PlaySamples: List<Sample>
  get() =
    listOf(
      Sample("quick-menu", "quick:resume") { QuickMenuSample {} },
      Sample("quick-menu-slots", null) { QuickMenuSample { it.pick(SlotAction.Save) } },
      Sample("quick-menu-overwrite", null) {
        QuickMenuSample {
          it.pick(SlotAction.Save)
          it.choose(FakeSlots[1])
        }
      },
      Sample("quick-menu-achievements", null) { QuickMenuSample { it.showAchievements() } },
      Sample("playing", null) {
        GameFrame()
        val toasts = remember {
          ToastState().also { it.show(Toast("Achievement unlocked · Town Founder", "1 point")) }
        }
        GameOverlay(toasts, fastForward = true)
      },
      Sample("slots-lower", null) {
        val scope = rememberCoroutineScope()
        val state = remember { QuickMenuState(FakeQuickMenu, scope) }
        LaunchedEffect(state) {
          state.open()
          state.pick(SlotAction.Save)
          state.focusedSlot = 2
        }
        StateSlotsContent(state)
      },
      Sample("play-lower-resting", null) {
        PlayLowerContent("µCity", null, null, null, null, awake = false, labelShows = true, {}, {})
      },
      Sample("play-lower-awake", null) {
        PlayLowerContent(
          "µCity",
          FakeRecord,
          "gambatte",
          manual = null,
          achievements = { FakeAchievements },
          awake = true,
          labelShows = false,
          {},
          {},
        )
      },
    )

/** The quick menu over a paused game, opened, then as [setUp] leaves it. */
@Composable
private fun BoxScope.QuickMenuSample(setUp: (QuickMenuState) -> Unit) {
  GameFrame()
  val scope = rememberCoroutineScope()
  val state = remember { QuickMenuState(FakeQuickMenu, scope) }
  LaunchedEffect(state) {
    state.open()
    setUp(state)
  }
  QuickMenu(state)
}

/** A paused game's picture, filling the screen as the session draws it. */
@Composable
private fun GameFrame() {
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    Image(
      remember { fakeFrame(0) },
      contentDescription = null,
      contentScale = ContentScale.Fit,
      filterQuality = FilterQuality.None,
      modifier = Modifier.fillMaxSize(),
    )
  }
}

/** A made-up frame of a handheld game, 160 by 144: sky, hills, blocks, varied by [seed]. */
internal fun fakeFrame(seed: Int): ImageBitmap {
  val image = ImageBitmap(160, 144)
  val canvas = Canvas(image)
  val paint = Paint()
  fun rect(color: Long, x: Int, y: Int, w: Int, h: Int) {
    paint.color = Color(color)
    canvas.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), paint)
  }
  val skies = listOf(0xFF8BB8E8, 0xFFF2B880, 0xFF2D3A6B, 0xFF9BD4C4)
  rect(skies[seed % skies.size], 0, 0, 160, 144)
  // Hills.
  for (i in 0 until 5) {
    val x = (i * 41 + seed * 17) % 180 - 20
    rect(0xFF4E8A4A, x, 88 - (i % 3) * 8, 46, 60)
  }
  // Ground.
  for (x in 0 until 160 step 16) {
    rect(0xFFA0603A, x, 120, 15, 11)
    rect(0xFF7A4528, x, 132, 15, 12)
  }
  // Blocks.
  for (i in 0 until 3) rect(0xFFE8C04A, 40 + i * 18 + seed * 6, 64, 14, 14)
  // The player.
  rect(0xFFD2443A, 24 + seed * 20, 104, 10, 16)
  return image
}

private val now = Clock.System.now()

private val FakeSlots =
  listOf(
    StateSlot(1, now - 2.days, fakeFrame(1)),
    StateSlot(2, now - 3.hours, fakeFrame(2)),
    StateSlot(3, now - 5.minutes, fakeFrame(3)),
    StateSlot(4),
    StateSlot(5),
    StateSlot(6),
  )

private val FakeAchievements =
  GameAchievements.Ready(
    game = "µCity",
    hardcore = false,
    items =
      listOf(
        AchievementItem(1, "Town Founder", "Build your first road", 1, unlocked = true),
        AchievementItem(2, "Power Up", "Build a power plant", 5, unlocked = true),
        AchievementItem(3, "Village", "Reach 500 people", 10, false, progress = "312/500"),
        AchievementItem(4, "Metropolis", "Reach 100,000 people", 50, unlocked = false),
      ),
  )

private object FakeQuickMenu : QuickMenuSession {
  override val title = "µCity"
  override val hardcore = false
  override val achievementsOn = false
  override val settings = MutableStateFlow(Settings())

  override fun updateSettings(change: (Settings) -> Settings) = settings.update(change)

  override suspend fun slots() = FakeSlots

  override suspend fun saveState(slot: Int): String? = null

  override suspend fun loadState(slot: Int): String? = null

  override fun setFastForward(on: Boolean) {}

  override suspend fun achievements(): GameAchievements = FakeAchievements

  override fun resume() {}

  override fun quit() {}
}

private val FakeRecord =
  GameRecord(
    lastPlayed = now - 1.days,
    saves =
      listOf(
        SaveStatus(
          emulator = "gambatte",
          state = SaveState.Synced,
          checkedAt = now - 20.minutes,
          syncedAt = now - 20.minutes,
          origin = SaveOrigin.OtherDevice("Steam Deck"),
        ),
      ),
    savesSync = true,
  )
