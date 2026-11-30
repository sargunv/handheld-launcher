package dev.sargunv.handheld.ui.play

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.sargunv.handheld.ui.design.Design
import dev.sargunv.handheld.ui.design.DesignScreen
import dev.sargunv.handheld.ui.design.FastForwardMark
import dev.sargunv.handheld.ui.design.InfoRow
import dev.sargunv.handheld.ui.design.ListRow
import dev.sargunv.handheld.ui.design.RowTextInset
import dev.sargunv.handheld.ui.design.Space
import dev.sargunv.handheld.ui.design.Text
import dev.sargunv.handheld.ui.design.TextRole
import dev.sargunv.handheld.ui.design.ToastPanel
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** An achievement of the running game, as the quick menu lists it. */
@Immutable
data class AchievementItem(
  val id: Long,
  val title: String,
  val description: String,
  val points: Int,
  val unlocked: Boolean,
  /** How far the player has got, such as `3/10`, for a locked achievement that measures it. */
  val progress: String? = null,
)

/** Where the running game's achievements stand. */
@Immutable
sealed interface GameAchievements {
  /** The game doesn't take part: the device isn't signed in, or the platform has none. */
  data object Off : GameAchievements

  data object Loading : GameAchievements

  /** RetroAchievements doesn't know the game, or has no achievements for it. */
  data object NoSet : GameAchievements

  /**
   * They couldn't be read: [label] says what failed, such as "Achievements unavailable" over why.
   */
  data class Failed(val label: String) : GameAchievements

  data class Ready(val game: String, val hardcore: Boolean, val items: List<AchievementItem>) :
    GameAchievements {
    val unlocked: Int
      get() = items.count { it.unlocked }
  }
}

/** What the quick menu's Achievements entry says. */
internal fun GameAchievements.summary(): String =
  when (this) {
    GameAchievements.Off -> "Off"
    GameAchievements.Loading -> "Loading"
    GameAchievements.NoSet -> "None"
    is GameAchievements.Failed -> "Unavailable"
    is GameAchievements.Ready -> "$unlocked of ${items.size}"
  }

/** The line over the list of achievements: how many are unlocked, or why there's no list. */
internal fun GameAchievements.note(): String =
  when (this) {
    GameAchievements.Off -> "Off\nSettings → Built-in player"
    GameAchievements.Loading -> "Loading"
    GameAchievements.NoSet -> "No achievements"
    is GameAchievements.Failed -> label
    is GameAchievements.Ready -> {
      listOfNotNull("$unlocked of ${items.size} unlocked", "Hardcore".takeIf { hardcore })
        .joinToString("\n")
    }
  }

/** Whether an achievement is unlocked, or how far along it is. */
private val AchievementItem.state: String
  get() =
    when {
      unlocked -> "Unlocked"
      progress != null -> progress
      else -> "Locked"
    }

private val AchievementItem.facts: String
  get() = listOf(description, points(points)).filter { it.isNotEmpty() }.joinToString("\n")

/**
 * The quick menu's list of the game's achievements, each a row focus steps through, after the line
 * that says how many are unlocked.
 */
@Composable
internal fun AchievementList(achievements: GameAchievements) {
  Column {
    AchievementsNote(achievements, Modifier.padding(horizontal = RowTextInset))
    if (achievements is GameAchievements.Ready) {
      for (item in achievements.items) {
        ListRow(
          "achievement:${item.id}",
          item.title,
          detail = item.facts,
          value = item.state,
          stateDescription = item.state,
        )
      }
    }
  }
}

/**
 * The game's achievements on the lower screen during play: the line that says how many are
 * unlocked, then each one, which nothing focuses.
 */
@Composable
internal fun AchievementsSection(achievements: GameAchievements, modifier: Modifier = Modifier) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    Text("Achievements", role = TextRole.Small, quiet = true)
    AchievementsNote(achievements)
    if (achievements is GameAchievements.Ready) {
      for (item in achievements.items) {
        InfoRow(item.title, detail = item.facts, value = item.state, quiet = !item.unlocked)
      }
    }
  }
}

@Composable
private fun AchievementsNote(achievements: GameAchievements, modifier: Modifier = Modifier) {
  Text(
    achievements.note(),
    modifier.padding(bottom = Space.s).testTag("achievements:note").semantics {
      liveRegion = LiveRegionMode.Polite
    },
    role = TextRole.Body,
    color =
      if (achievements is GameAchievements.Failed) Design.colors.fail else Design.colors.quiet,
  )
}

// A no-break space keeps the count with its unit when the line wraps.
private fun points(points: Int) = if (points == 1) "1\u00A0point" else "$points\u00A0points"

/** A short message over the game, such as an unlocked achievement. */
@Immutable data class Toast(val title: String, val detail: String? = null)

/** The toasts waiting to show over the game, one at a time, each for [duration]. */
@Stable
class ToastState(internal val duration: Duration = 4.seconds) {
  private val queue = mutableStateListOf<Toast>()

  /** The toast showing now, or null. */
  val current: Toast?
    get() = queue.firstOrNull()

  fun show(toast: Toast) {
    queue += toast
  }

  internal fun dismiss(toast: Toast) {
    if (queue.firstOrNull() == toast) queue.removeAt(0)
  }
}

/** The toast for an unlocked achievement. */
fun unlockedToast(title: String, points: Int): Toast =
  Toast("Achievement unlocked", "$title\n${points(points)}")

/**
 * What shows over the running game: [toasts]' toasts at the top, one at a time, and while
 * [fastForward], its mark in the top corner. Neither takes focus. Like the quick menu, it's dark in
 * either theme.
 */
@Composable
fun GameOverlay(toasts: ToastState, fastForward: Boolean, modifier: Modifier = Modifier) {
  val toast = toasts.current
  if (toast != null) {
    LaunchedEffect(toast) {
      delay(toasts.duration)
      toasts.dismiss(toast)
    }
  }
  if (toast == null && !fastForward) return
  DesignScreen(modifier, backdrop = false, dark = true) {
    Box(Modifier.fillMaxSize().padding(Space.xl)) {
      if (toast != null) {
        ToastPanel(toast.title, Modifier.align(Alignment.TopCenter), toast.detail, tag = "toast")
      }
      if (fastForward) FastForwardMark(Modifier.align(Alignment.TopEnd).testTag("fastForward"))
    }
  }
}
