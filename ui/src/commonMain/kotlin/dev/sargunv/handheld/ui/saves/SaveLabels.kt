package dev.sargunv.handheld.ui.saves

import dev.sargunv.handheld.data.library.GameRecord
import dev.sargunv.handheld.data.saves.SaveOrigin
import dev.sargunv.handheld.data.saves.SaveState
import dev.sargunv.handheld.data.saves.SaveStatus
import dev.sargunv.handheld.domain.emulator.EmulatorId
import dev.sargunv.handheld.domain.emulator.EmulatorRegistry
import dev.sargunv.handheld.domain.saves.BuiltInSaves
import dev.sargunv.handheld.ui.game.BUILT_IN_NAME
import kotlin.time.Instant

/**
 * The player's [record] with a game on one line, as of [now]: when it was last played, and its
 * saves' state, such as "Last played 3 days ago · Saved on Steam Deck · Synced".
 */
internal fun recordLine(record: GameRecord, now: Instant): String =
  listOfNotNull(
      record.lastPlayed?.let { "Last played ${ago(it, now)}" } ?: "Never played",
      if (record.savesSync) record.saves.firstOrNull()?.let(::saveLine) else SAVES_ON_DEVICE_ONLY,
    )
    .joinToString(" · ")

/** Where a save came from and where it stands, such as "Saved on Steam Deck · Synced". */
internal fun saveLine(status: SaveStatus): String =
  listOfNotNull(status.origin?.let(::savedOn), status.state.label).joinToString(" · ")

private fun savedOn(origin: SaveOrigin): String =
  when (origin) {
    SaveOrigin.ThisDevice -> "Saved on this device"
    is SaveOrigin.OtherDevice -> "Saved on ${origin.name ?: "another device"}"
  }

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
 * The emulator RomM files a save under, by a name the player knows: "Built-in" for the app's own
 * player, or a standalone app's name. Null for one the app can't name, since RomM's own tag is
 * machinery.
 */
internal fun emulatorName(emulator: String?): String? =
  when {
    emulator == null -> null
    BuiltInSaves.isBuiltIn(emulator) -> BUILT_IN_NAME
    else -> EmulatorRegistry[EmulatorId(emulator)]?.displayName
  }
