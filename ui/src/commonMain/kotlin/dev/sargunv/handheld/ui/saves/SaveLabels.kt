package dev.sargunv.handheld.ui.saves

import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.saves.BUILT_IN_APP
import dev.sargunv.handheld.data.saves.EarlierSave
import dev.sargunv.handheld.data.saves.RestoreResult
import dev.sargunv.handheld.data.saves.SaveHistory
import dev.sargunv.handheld.data.saves.SaveOrigin
import dev.sargunv.handheld.data.saves.SaveState
import dev.sargunv.handheld.data.saves.SaveStatus
import dev.sargunv.handheld.data.saves.saveApp
import dev.sargunv.handheld.domain.emulator.EmulatorId
import dev.sargunv.handheld.domain.emulator.EmulatorRegistry
import dev.sargunv.handheld.ui.game.BUILT_IN_NAME
import dev.sargunv.handheld.ui.labelled
import kotlin.time.Instant

/**
 * When the player last played a game, from its [record], as of [now], such as "Played 3 days ago",
 * and for a game whose saves don't sync, that they stay here.
 */
internal fun playedLines(record: GameRecord, now: Instant): List<String> =
  listOfNotNull(
    record.lastPlayed?.let { "Played ${ago(it, now)}" } ?: "Never played",
    SAVES_ON_DEVICE_ONLY.takeUnless { record.savesSync },
  )

/**
 * Where a game's latest save stands, from its [record] alone, in a word or two as a save's status
 * line starts, such as "Synced" or "Newer save on RomM". It's what the device knows without asking
 * RomM, so it's as of the last sync, and a game never played here may have saves on RomM.
 */
internal fun latestSaveState(record: GameRecord): String {
  if (!record.savesSync) return ON_THIS_DEVICE_ONLY
  return when (val latest = record.saves.firstOrNull()?.state) {
    null -> NO_SAVE_HERE
    SaveState.Synced -> "Synced"
    SaveState.ServerNewer -> "Newer save on RomM"
    SaveState.Conflict -> "Conflict"
    SaveState.NoFolder -> "Save on RomM"
    is SaveState.NotSynced -> "Not synced"
  }
}

/** What a local game's record says of its saves, which stay on the device. */
internal const val SAVES_ON_DEVICE_ONLY = "Saves kept on this device"

/**
 * Where one app's saves of a game stand: its [state], such as "Synced", and under it the [detail],
 * such as "Saved on Steam Deck, 2 hours ago". [app] names the app when the game has saves of more
 * than one.
 */
internal data class SaveLine(val state: String, val detail: String? = null, val app: String? = null)

/**
 * Where a game's saves stand, one line per app it has saves of, as of [now]: from [statuses], the
 * game's saves on this device, and [history], its saves on RomM, or null while they load or while
 * signed out. None while there's nothing to go on yet. It says the game has no save only when RomM
 * has said so.
 */
internal fun saveStatusLines(
  statuses: List<SaveStatus>,
  history: SaveHistory?,
  now: Instant,
): List<SaveLine> {
  val current = history?.current.orEmpty()
  val apps =
    (statuses.map { saveApp(it.emulator) } + current.map { it.app } + history?.apps.orEmpty())
      .distinct()
  if (apps.isEmpty()) {
    return when {
      history == null -> emptyList()
      history.rommError != null -> listOf(SaveLine(NO_SAVE_HERE, "RomM out of reach"))
      else -> listOf(SaveLine(NO_SAVE_YET))
    }
  }
  return apps.map { app ->
    val status = statuses.find { saveApp(it.emulator) == app }
    val onRomm = current.find { it.app == app }
    val line =
      when (val state = status?.state) {
        null ->
          if (onRomm != null) SaveLine("Save on RomM", from(onRomm))
          else SaveLine("Earlier saves only")
        SaveState.Synced -> {
          // The save on RomM that was the same as the device's, which says when it was made.
          val inStep =
            (current + history?.saves.orEmpty()).find {
              it is EarlierSave.OnRomm && it.save.id == status.serverSaveId
            }
          if (onRomm != null && inStep != null && onRomm.savedAt > inStep.savedAt) {
            // Another device sent a newer save since, which the next play takes.
            SaveLine("Newer save on RomM", from(onRomm))
          } else {
            val at = (inStep?.savedAt ?: status.syncedAt)?.let { ago(it, now) }
            val origin = status.origin
            SaveLine(
              "Synced",
              when {
                origin != null -> listOfNotNull(savedOn(origin), at).joinToString(", ")
                at != null -> "Saved $at"
                else -> null
              },
            )
          }
        }
        SaveState.ServerNewer -> SaveLine("Newer save on RomM", onRomm?.let(::from))
        SaveState.Conflict -> SaveLine("Conflict", "Choose at the next play")
        SaveState.NoFolder -> SaveLine("Save on RomM", "Emulator has no save folder yet")
        is SaveState.NotSynced -> SaveLine("Not synced", state.reason)
      }
    if (apps.size > 1) line.copy(app = appName(app)) else line
  }
}

/** Where [version] came from, such as "From Thor". */
private fun from(version: EarlierSave) = "From ${deviceName(version.from).decapitalized()}"

/** What a game's saves say before it has any, as RomM says. */
internal const val NO_SAVE_YET = "No save yet"

/** What a game's saves say when this device has none, and RomM hasn't said. */
internal const val NO_SAVE_HERE = "No save on this device"

/** What a local game's saves say: they don't sync. */
internal const val ON_THIS_DEVICE_ONLY = "On this device only"

/** Where a save came from, such as "Saved on Steam Deck". */
internal fun savedOn(origin: SaveOrigin): String = "Saved on ${deviceName(origin).decapitalized()}"

/** A save's device and when it was saved, such as "Saved on Thor, 3 days ago". */
internal fun savedOnAt(version: EarlierSave, now: Instant): String =
  "Saved on ${deviceName(version.from).decapitalized()}, ${ago(version.savedAt, now)}"

/** [THIS_DEVICE] and [ANOTHER_DEVICE] mid-sentence, where a device's own name stays as it is. */
private fun String.decapitalized() =
  if (this == THIS_DEVICE || this == ANOTHER_DEVICE) lowercase() else this

/** The device a save came from, by its name, or [THIS_DEVICE], or [ANOTHER_DEVICE]. */
internal fun deviceName(origin: SaveOrigin?): String =
  when (origin) {
    SaveOrigin.ThisDevice -> THIS_DEVICE
    is SaveOrigin.OtherDevice -> origin.name ?: ANOTHER_DEVICE
    null -> ANOTHER_DEVICE
  }

/** The name that stands for this device in a save's history. */
internal const val THIS_DEVICE = "This device"

/** The name that stands for a device RomM doesn't name, as for this device before a reinstall. */
internal const val ANOTHER_DEVICE = "Another device"

/**
 * The app a save belongs to, as [saveApp] names it, by a name the player knows: "Built-in" for the
 * app's own player, or a standalone app's name. RomM's own tag is machinery, so an app the launcher
 * can't name is "Another app".
 */
internal fun appName(app: String?): String =
  when (app) {
    null -> ANOTHER_APP
    BUILT_IN_APP -> BUILT_IN_NAME
    else -> EmulatorRegistry[EmulatorId(app)]?.displayName ?: ANOTHER_APP
  }

private const val ANOTHER_APP = "Another app"

/** How a restore went, as the platform's launcher says. */
sealed interface RestoreOutcome {
  /** The version is the current save. It reaches RomM at the next sync when [uploadError] says. */
  data class Restored(val uploadError: String? = null) : RestoreOutcome

  /** Nothing changed, for [reason]. */
  data class Failed(val reason: String?) : RestoreOutcome
}

/** What [result], from save sync, means for the player. */
fun restoreOutcome(result: RestoreResult): RestoreOutcome =
  when (result) {
    is RestoreResult.Restored -> RestoreOutcome.Restored(result.uploadError)
    RestoreResult.OtherApp -> RestoreOutcome.Failed("Saved with another app")
    RestoreResult.NotASave -> RestoreOutcome.Failed("Not a save")
    is RestoreResult.NoFolder -> RestoreOutcome.Failed("Emulator has no save folder yet")
  }

/** What the player reads once restoring [version] ended as [outcome], as of [now]. */
internal fun restoreLabel(version: EarlierSave, outcome: RestoreOutcome, now: Instant): String =
  when (outcome) {
    is RestoreOutcome.Restored ->
      listOfNotNull(
          "Restored",
          savedOnAt(version, now),
          "Goes to RomM at the next sync".takeIf { outcome.uploadError != null },
        )
        .joinToString("\n")
    is RestoreOutcome.Failed -> labelled("Restore failed", outcome.reason)
  }

/** Why a restore can't start while a game plays. */
const val STILL_PLAYING = "Game still playing"
