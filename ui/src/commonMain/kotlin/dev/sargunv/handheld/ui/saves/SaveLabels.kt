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
 * The player's [record] with a game on one line, as of [now]: when it was last played, and the
 * short form of its saves' state, such as "Last played 3 days ago · Synced".
 */
internal fun recordLine(record: GameRecord, now: Instant): String =
  listOfNotNull(
      record.lastPlayed?.let { "Last played ${ago(it, now)}" } ?: "Never played",
      if (record.savesSync) record.saves.firstOrNull()?.state?.label else SAVES_ON_DEVICE_ONLY,
    )
    .joinToString(" · ")

/** A save's state, as a label. */
internal val SaveState.label: String
  get() =
    when (this) {
      SaveState.Synced -> "Synced"
      SaveState.ServerNewer -> "Newer save on RomM"
      SaveState.Conflict -> "Save conflict"
      SaveState.NoFolder -> "Save on RomM"
      is SaveState.NotSynced -> "Not synced"
    }

/** What a local game's record says of its saves, which stay on the device. */
internal const val SAVES_ON_DEVICE_ONLY = "Saves kept on this device"

/**
 * Where a game's saves stand, one line per app it has saves of, as of [now]: from [statuses], the
 * game's saves on this device, and [history], its saves on RomM, or null while they load or when
 * RomM is out of reach. Each line names its app only when there's more than one, such as "Built-in
 * · Saved on Steam Deck · 2 hours ago · Synced". None while there's nothing to go on yet.
 */
internal fun saveStatusLines(
  statuses: List<SaveStatus>,
  history: SaveHistory?,
  now: Instant,
): List<String> {
  val current = history?.current.orEmpty()
  val apps =
    (statuses.map { saveApp(it.emulator) } + current.map { it.app } + history?.apps.orEmpty())
      .distinct()
  if (apps.isEmpty()) return if (history == null) emptyList() else listOf(NO_SAVE_YET)
  return apps.map { app ->
    val status = statuses.find { saveApp(it.emulator) == app }
    val onRomm = current.find { it.app == app }
    val line =
      when (val state = status?.state) {
        null -> if (onRomm != null) labelled("Save on RomM", from(onRomm)) else "Earlier saves only"
        SaveState.Synced -> {
          // The save on RomM that was the same as the device's, which says when it was made.
          val inStep =
            (current + history?.saves.orEmpty()).find {
              it is EarlierSave.OnRomm && it.save.id == status.serverSaveId
            }
          if (onRomm != null && inStep != null && onRomm.savedAt > inStep.savedAt) {
            // Another device sent a newer save since, which the next play takes.
            labelled("Newer save on RomM", from(onRomm))
          } else {
            listOfNotNull(
                status.origin?.let(::savedOn),
                (inStep?.savedAt ?: status.syncedAt)?.let { ago(it, now) },
                "Synced",
              )
              .joinToString(" · ")
          }
        }
        SaveState.ServerNewer -> labelled("Newer save on RomM", onRomm?.let(::from))
        SaveState.Conflict -> "Conflict · Choose at the next play"
        SaveState.NoFolder -> "Save on RomM · Emulator has no save folder yet"
        is SaveState.NotSynced -> labelled("Not synced", state.reason)
      }
    if (apps.size > 1) "${appName(app)} · $line" else line
  }
}

/** Where [version] came from, such as "from Thor". */
private fun from(version: EarlierSave) = "from ${deviceName(version.from).decapitalized()}"

/** What a game's saves say before it has any. */
internal const val NO_SAVE_YET = "No save yet"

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
        .joinToString(" · ")
    is RestoreOutcome.Failed -> labelled("Restore failed", outcome.reason)
  }

/** Why a restore can't start while a game plays. */
const val STILL_PLAYING = "Game still playing"
