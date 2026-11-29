package dev.sargunv.handheld.data.saves

import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.JsonFile
import dev.sargunv.handheld.data.romm.RommClient
import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.data.romm.RommSave
import dev.sargunv.handheld.domain.saves.BuiltInSaves
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** The slot the launcher's saves pair on between devices. Argosy's default saves use it too. */
internal const val SAVE_SLOT = "autosave"

/**
 * A game's save on this device.
 *
 * @param emulator the emulator, as the server files the game's saves under it.
 * @param owner what keeps the save file on this device, which names the game's sync record and
 *   history. It's the emulator, unless several of the server's emulators share one file.
 * @param sharesWith the other emulators whose saves of the game are the same as this one's, so a
 *   pull takes the newest of any of them. Pushes still go under [emulator].
 */
@ConsistentCopyVisibility
data class GameSave
internal constructor(
  val romId: Long,
  val emulator: String,
  internal val unit: SaveUnit,
  val owner: String = emulator,
  val sharesWith: Set<String> = emptySet(),
) {
  internal val key: String
    get() = historyKey(romId, owner)
}

/** What names the sync record and history of the ROM [romId]'s save that [owner] keeps. */
private fun historyKey(romId: Long, owner: String): String =
  "$romId-${owner.replace(UnsafeKeyChars, "_")}"

private val UnsafeKeyChars = Regex("[^A-Za-z0-9._-]")

/**
 * The save memory at [saveRam] of the ROM [romId], as the built-in session keeps it when the core
 * [coreLibrary] runs the game. Only that file syncs: the save states beside it stay on this device,
 * and so do the backups the session keeps there as `<name>.<time>.bak`.
 *
 * The server keeps each core's saves apart, but every core uses the game's one file, so the file
 * has one sync record and one history, whichever core ran last. After a switch of cores, the file
 * only goes to the new core's saves once that core changes it, and a switch back pulls the old
 * core's save only after copying the file into the history.
 */
fun builtInGameSave(romId: Long, coreLibrary: String, saveRam: File): GameSave =
  GameSave(
    romId,
    BuiltInSaves.emulatorOf(coreLibrary),
    FileUnit(listOf(saveRam)),
    owner = BUILT_IN_APP,
  )

/** What names the ROM [romId]'s built-in saves in the history, whichever core made them. */
internal fun builtInHistoryKey(romId: Long): String = historyKey(romId, BUILT_IN_APP)

/**
 * What keeps the built-in session's saves on this device, for [GameSave.owner], and the app of the
 * built-in session's saves under every core, for [saveApp].
 */
const val BUILT_IN_APP = "builtin"

/**
 * The app RomM's [emulator] tag belongs to, as the player tells saves apart: [BUILT_IN_APP] for the
 * built-in session under any core, else the tag itself. Null when RomM doesn't say.
 */
fun saveApp(emulator: String?): String? =
  if (emulator != null && BuiltInSaves.isBuiltIn(emulator)) BUILT_IN_APP else emulator

/** The save file on this device, as it was when the conflict was found. */
data class DeviceSave(val file: File, val sizeBytes: Long, val modifiedAt: Instant)

/** What a [SaveSync] call did. */
sealed interface SaveSyncResult {
  /** Neither the device nor the server has a save for the game. */
  data object NoSave : PushResult

  /** Neither copy changed since the last sync, or both hold the same bytes. */
  data class UpToDate(val file: File) : PushResult

  /**
   * The server's save replaced the device's at [file]. [previous] is where the device's old save,
   * if it had one, is kept in the history.
   */
  data class Pulled(val file: File, val save: RommSave, val previous: File?) : SaveSyncResult

  /** The device's save at [file] went to the server as [save]. */
  data class Pushed(val file: File, val save: RommSave) : PushResult

  /**
   * Both copies changed since the last sync, so the player has to choose one with
   * [SaveSync.resolve]. Nothing was written.
   *
   * [reverted] marks the device's copy as the one a pull replaced while the emulator may still have
   * been running: the emulator likely wrote the save it held in memory over the pulled one. It
   * counts as a change on both sides, so it isn't sent as the newest save.
   */
  data class Conflict(
    val device: DeviceSave,
    val server: RommSave,
    val reverted: Boolean = false,
  ) : PushResult

  /**
   * The server has a save to pull, but none of [folders] exists and can be written: the emulator
   * hasn't made its save folder yet, or the device keeps other apps' folders from the launcher.
   */
  data class NoFolder(val folders: List<String>) : SaveSyncResult

  /**
   * The server's save [server] is newer and the device's didn't change, or the device has none, so
   * there's nothing to push. [SaveSync.push] leaves the device's save alone; the next
   * [SaveSync.sync] pulls it.
   */
  data class ServerNewer(val server: RommSave) : PushResult

  /**
   * The player chose [kept] in a conflict, which is now the save at [file] and the slot's newest
   * save [save] on the server. The other copy is kept in the history, and on the server: the
   * server's old save when the device's copy won, or a separate upload when the server's won. That
   * upload can fail, which [uploadError] says; the history still has the copy.
   */
  data class Resolved(
    val kept: SaveCopy,
    val file: File,
    val save: RommSave,
    val uploadError: String? = null,
  ) : SaveSyncResult
}

/** What [SaveSync.push] did, which never writes to the device. */
sealed interface PushResult : SaveSyncResult

/**
 * Syncs games' saves with a RomM server: one file per game, or a game's save folders as one zip.
 *
 * It keeps a record per game of what it last synced, in [records], so it can tell which copies
 * changed since: a save on the device changed when its hash differs from the record's, and the
 * server's when its newest save in [SAVE_SLOT] isn't the one recorded. It never replaces a save on
 * the device without first copying it into [history], and it never deletes one.
 *
 * Calls run one at a time. Each one notes how it ended for the game's save, which [statuses] reads.
 *
 * @param staging where downloads go before they're checked.
 * @param deviceId the server's id for this device, which tells this device's saves from others'.
 */
class SaveSync(
  private val client: RommClient,
  private val records: File,
  private val history: File,
  private val staging: File,
  private val clock: Clock = Clock.System,
  private val deviceId: String? = null,
) {
  private val mutex = Mutex()

  /** Counts the statuses written, so [statuses] reads them again after each. */
  private val statusWrites = MutableStateFlow(0)

  /**
   * Where each of the ROM [romId]'s saves on this device stands with the server, as of its latest
   * sync, the latest first, and again after each sync. It reads only what's on the device. A save
   * that has never synced, or that neither side has, isn't listed.
   */
  fun statuses(romId: Long): Flow<List<SaveStatus>> =
    statusWrites
      .map {
        File(records, STATUS_FOLDER)
          .listFiles { file -> file.name.startsWith("$romId-") && file.extension == "json" }
          .orEmpty()
          .mapNotNull { JsonFile(it, StoredStatus.serializer()).read()?.toStatus() }
          .sortedByDescending { it.checkedAt }
      }
      .flowOn(Dispatchers.IO)
      .distinctUntilChanged()

  /**
   * What [statuses] says for each ROM with a save status, by ROM id, read again after each sync.
   */
  fun statuses(): Flow<Map<Long, List<SaveStatus>>> =
    statusWrites
      .map {
        File(records, STATUS_FOLDER)
          .listFiles { file -> file.extension == "json" }
          .orEmpty()
          .mapNotNull { file ->
            val romId = file.name.substringBefore('-').toLongOrNull() ?: return@mapNotNull null
            JsonFile(file, StoredStatus.serializer()).read()?.toStatus()?.let { romId to it }
          }
          .groupBy({ it.first }, { it.second })
          .mapValues { (_, statuses) -> statuses.sortedByDescending { it.checkedAt } }
      }
      .flowOn(Dispatchers.IO)
      .distinctUntilChanged()

  /** Runs [block], a call for [game], and notes how it ended, or that it failed. */
  private suspend fun <T : SaveSyncResult> tracked(game: GameSave, block: suspend () -> T): T {
    val result =
      try {
        block()
      } catch (e: RommException) {
        noteStatus(game, SaveState.NotSynced(e.message))
        throw e
      } catch (e: IOException) {
        noteStatus(game, SaveState.NotSynced(e.message))
        throw e
      }
    when (result) {
      SaveSyncResult.NoSave -> forgetStatus(game)
      is SaveSyncResult.UpToDate -> noteStatus(game, SaveState.Synced)
      is SaveSyncResult.Pulled -> noteStatus(game, SaveState.Synced, originOf(result.save))
      is SaveSyncResult.Pushed -> noteStatus(game, SaveState.Synced, SaveOrigin.ThisDevice)
      is SaveSyncResult.Conflict -> noteStatus(game, SaveState.Conflict)
      is SaveSyncResult.NoFolder -> noteStatus(game, SaveState.NoFolder)
      is SaveSyncResult.ServerNewer -> noteStatus(game, SaveState.ServerNewer)
      is SaveSyncResult.Resolved ->
        noteStatus(
          game,
          SaveState.Synced,
          if (result.kept == SaveCopy.Device) SaveOrigin.ThisDevice else originOf(result.save),
        )
    }
    return result
  }

  /** Forgets [game]'s status, once neither side has its save. */
  private fun forgetStatus(game: GameSave) {
    if (statusFile(game).delete()) statusWrites.update { it + 1 }
  }

  private fun statusFile(game: GameSave) = File(records, "$STATUS_FOLDER/${game.key}.json")

  /**
   * Notes that [game]'s save is in [state] now. A save that's [SaveState.Synced] came from
   * [origin], or from where it came before when that isn't known; any other state keeps when and
   * from where it last synced.
   */
  private fun noteStatus(game: GameSave, state: SaveState, origin: SaveOrigin? = null) {
    val file = JsonFile(statusFile(game), StoredStatus.serializer())
    val before = file.read()
    val now = clock.now().toEpochMilliseconds()
    val synced = state == SaveState.Synced
    val status =
      StoredStatus(
        emulator = game.emulator,
        state = StoredState.of(state),
        reason = (state as? SaveState.NotSynced)?.reason,
        checkedAt = now,
        syncedAt = if (synced) now else before?.syncedAt,
        origin = (if (synced) origin?.let(StoredOrigin::of) else null) ?: before?.origin,
        serverSaveId =
          (if (synced) recordFile(game).read()?.serverSaveId else null) ?: before?.serverSaveId,
      )
    try {
      file.write(status)
    } catch (e: IOException) {
      // The save synced or not either way; only the note of it is lost.
      Logger.withTag("SaveSync").w(e) { "Couldn't note the status of ${game.key}" }
    }
    statusWrites.update { it + 1 }
  }

  /** The device [save] came from, or null when the server doesn't say. */
  private fun originOf(save: RommSave): SaveOrigin? {
    val origin = save.originDeviceId ?: return null
    if (origin == deviceId) return SaveOrigin.ThisDevice
    return SaveOrigin.OtherDevice(save.deviceSyncs.find { it.deviceId == origin }?.deviceName)
  }

  /**
   * Brings [game]'s save in step with the server: pulls the server's save when only it changed or
   * the device has none, pushes the device's when only that changed, and reports a
   * [SaveSyncResult.Conflict] when both did.
   *
   * @param emulatorMayRun whether the emulator that keeps the save may still be running, so it
   *   could write the save it holds in memory over a pulled one. A pull then remembers the copy it
   *   replaced, and a later sync that finds that copy back reports a conflict instead of sending
   *   it.
   * @throws RommException when the server can't be reached or refuses a call.
   * @throws IOException when a save file can't be read or written.
   */
  suspend fun sync(game: GameSave, emulatorMayRun: Boolean = false): SaveSyncResult =
    mutex.withLock {
      withContext(Dispatchers.IO) {
        tracked(game) {
          val local = game.unit.read()
          when (val found = settle(game, local)) {
            is SaveSyncResult.ServerNewer -> pull(game, found.server, local, emulatorMayRun)
            else -> found
          }
        }
      }
    }

  /**
   * Like [sync], but never writes to the device: when [sync] would pull, it reports
   * [SaveSyncResult.ServerNewer] instead. For while the game runs, since an emulator holds its save
   * in memory and would write over a pulled one.
   *
   * @throws RommException when the server can't be reached or refuses a call.
   * @throws IOException when the save file can't be read.
   */
  suspend fun push(game: GameSave): PushResult = mutex.withLock {
    withContext(Dispatchers.IO) { tracked(game) { settle(game, game.unit.read()) } }
  }

  /**
   * Compares [game]'s save [local] with the server's. Pushes it when only it changed, and records
   * it as synced when both hold the same bytes.
   */
  private suspend fun settle(game: GameSave, local: LocalCopy?): PushResult {
    val record = recordFile(game).read()
    val server = latestOnServer(game)
    val localHash = local?.hash
    val localChanged = localHash != null && localHash != record?.localHash
    val serverChanged = server != null && !record.matches(server)
    return when {
      local == null && server == null -> SaveSyncResult.NoSave
      local == null -> SaveSyncResult.ServerNewer(server!!)
      !localChanged && !serverChanged -> SaveSyncResult.UpToDate(local.file)
      !localChanged -> SaveSyncResult.ServerNewer(server!!)
      // The copy a pull replaced came back: the emulator wrote its old save over the pulled one.
      server != null && localHash == record?.replacedHash ->
        SaveSyncResult.Conflict(deviceSave(local), server, reverted = true)
      !serverChanged -> push(game, local)
      localHash == server.contentHash -> {
        record(game, local.hash, server)
        SaveSyncResult.UpToDate(local.file)
      }
      else -> SaveSyncResult.Conflict(deviceSave(local), server)
    }
  }

  private fun deviceSave(local: LocalCopy) =
    DeviceSave(local.file, local.bytes.size.toLong(), local.modifiedAt)

  /**
   * Settles [conflict] by keeping the [keep] copy. The other copy goes to the history first, and to
   * the server as a separate save when it's the device's.
   *
   * @param emulatorMayRun as for [sync], when the server's copy replaces the device's.
   * @throws RommException when the server can't be reached or refuses the kept copy.
   * @throws IOException when a save file can't be read or written.
   */
  suspend fun resolve(
    game: GameSave,
    conflict: SaveSyncResult.Conflict,
    keep: SaveCopy,
    emulatorMayRun: Boolean = false,
  ): SaveSyncResult.Resolved = mutex.withLock {
    withContext(Dispatchers.IO) {
      tracked(game) { resolveLocked(game, conflict, keep, emulatorMayRun) }
    }
  }

  private suspend fun resolveLocked(
    game: GameSave,
    conflict: SaveSyncResult.Conflict,
    keep: SaveCopy,
    emulatorMayRun: Boolean,
  ): SaveSyncResult.Resolved {
    val local = game.unit.read() ?: throw IOException("Save missing")
    val file = local.file
    return when (keep) {
      SaveCopy.Device -> {
        val serverBytes = download(conflict.server)
        keepServerCopy(game, conflict.server, serverBytes)
        val pushed = upload(game, local.name, local.bytes, SAVE_SLOT)
        record(game, local.hash, pushed)
        SaveSyncResult.Resolved(keep, file, pushed)
      }
      SaveCopy.Server -> {
        val kept = keepDeviceCopy(game, local)
        // A name of its own, so the upload doesn't replace an earlier one.
        val stamp = clock.now().toString().replace(':', '-')
        val base = local.name.substringBeforeLast('.')
        val extension = local.name.substringAfterLast('.', "")
        val name = "$base (conflict $stamp).$extension"
        val uploadError =
          try {
            upload(game, name, local.bytes, slot = null)
            null
          } catch (e: RommException) {
            e.message
          }
        val serverBytes = download(conflict.server)
        val replaced = replace(game, file, serverBytes, keptAs = kept)
        recordPull(game, conflict.server, serverBytes, replaced, emulatorMayRun)
        SaveSyncResult.Resolved(keep, file, conflict.server, uploadError)
      }
    }
  }

  /**
   * The earlier versions of the ROM [romId]'s saves, newest first: the server's in [SAVE_SLOT], but
   * for each app's newest, which is its current save, and the saves kept in the history that the
   * server doesn't hold for the same app. The apps are as [saveApp] names them, so the built-in
   * session's saves under every core are one app's, as its one save file is. It only reads, so it
   * doesn't wait for a sync under way. When the server is out of reach, it lists the kept saves
   * alone.
   */
  suspend fun history(romId: Long): SaveHistory =
    withContext(Dispatchers.IO) {
      // The history's other files, such as save states, aren't saves to restore.
      val kept = keptSaves(history, romId).filter { it.isSave }
      val server =
        try {
          client.saves(romId = romId).filter { it.slot == SAVE_SLOT }
        } catch (e: RommException) {
          return@withContext SaveHistory(kept.map(EarlierSave::Kept), emptyList(), e.message)
        }
      val byApp = server.groupBy { saveApp(it.emulator) }
      val current =
        byApp.values.map { saves -> saves.maxWith(compareBy({ it.updatedAt }, { it.id })) }
      // A kept copy is only the same version as a server save of its own app: another app's can't
      // restore in its place.
      val onServer = byApp.mapValues { (_, saves) ->
        saves.mapNotNullTo(mutableSetOf()) { it.contentHash?.lowercase() }
      }
      val earlier =
        (server - current.toSet()).map { EarlierSave.OnRomm(it, originOf(it)) } +
          kept
            .filterNot { holds(onServer[it.emulator].orEmpty(), File(it.path)) }
            .map(EarlierSave::Kept)
      SaveHistory(
        earlier.sortedByDescending { it.savedAt },
        current.map { EarlierSave.OnRomm(it, originOf(it)) },
        rommError = null,
      )
    }

  /** Whether [hashes], the server's, include the hash of [file]'s bytes, as RomM hashes either. */
  private fun holds(hashes: Set<String>, file: File): Boolean {
    val bytes =
      try {
        file.readBytes()
      } catch (e: IOException) {
        Logger.withTag("SaveSync").w(e) { "Couldn't read $file" }
        return false
      }
    return md5(bytes) in hashes || contentHash(bytes) in hashes
  }

  /**
   * Makes [version] [game]'s current save, on the device and on the server. The device's save goes
   * to the history first. Then [version] is written in its place and goes to the server as the
   * newest save in [SAVE_SLOT], and the sync is recorded, so the next one finds both in step.
   *
   * A copy kept in the history restores without the server: when the upload fails, the device keeps
   * the restored save, and the next sync sends it, since only the device's copy changed. A version
   * only on the server needs it.
   *
   * @param emulatorMayRun as for [sync]: the emulator may write the save it holds over the restored
   *   one, which the next sync then reports as a conflict.
   * @throws RommException when the server's [version] can't be downloaded.
   * @throws IOException when a save file can't be read or written.
   */
  suspend fun restore(
    game: GameSave,
    version: EarlierSave,
    emulatorMayRun: Boolean = false,
  ): RestoreResult = mutex.withLock {
    withContext(Dispatchers.IO) { restoreLocked(game, version, emulatorMayRun) }
  }

  private suspend fun restoreLocked(
    game: GameSave,
    version: EarlierSave,
    emulatorMayRun: Boolean,
  ): RestoreResult {
    if (!version.belongsTo(game)) return RestoreResult.OtherApp
    // Read from the history again, so only a copy it kept as a save goes in place of one.
    if (version is EarlierSave.Kept && !isKeptSave(File(version.kept.path))) {
      return RestoreResult.NotASave
    }
    val (name, bytes) =
      when (version) {
        is EarlierSave.OnRomm -> version.save.fileName to download(version.save)
        is EarlierSave.Kept -> version.kept.name to File(version.kept.path).readBytes()
      }
    val unit = game.unit
    val target =
      unit.read()?.file ?: unit.target(name) ?: return RestoreResult.NoFolder(unit.folders())
    val replaced = replace(game, target, bytes)
    val written = unit.read()
    val file = written?.file ?: target
    val pushed =
      try {
        upload(game, written?.name ?: name, bytes, SAVE_SLOT)
      } catch (e: RommException) {
        // The record keeps the server's side of the last sync, and counts the device's as changed,
        // so the next sync sends the restored save, unless the server's changed too. The copy
        // the emulator may write back counts as a change on both.
        val record = recordFile(game)
        record.read()?.let {
          record.write(
            it.copy(localHash = null, replacedHash = replaced?.hash.takeIf { emulatorMayRun }),
          )
        }
        noteStatus(game, SaveState.NotSynced(e.message))
        return RestoreResult.Restored(file, replaced?.history, save = null, uploadError = e.message)
      }
    recordPull(game, pushed, bytes, replaced, emulatorMayRun)
    noteStatus(game, SaveState.Synced, version.from ?: SaveOrigin.OtherDevice(null))
    return RestoreResult.Restored(file, replaced?.history, pushed)
  }

  /** Whether this is a version of [game]'s save: the same emulator's, or one the save shares. */
  private fun EarlierSave.belongsTo(game: GameSave): Boolean =
    when (this) {
      is EarlierSave.OnRomm -> {
        val emulator = save.emulator
        emulator == game.emulator ||
          emulator in game.sharesWith ||
          // The built-in session keeps one file for every core.
          game.owner == BUILT_IN_APP && saveApp(emulator) == BUILT_IN_APP
      }
      is EarlierSave.Kept ->
        File(kept.path).canonicalFile.parentFile == File(history, game.key).canonicalFile
    }

  /** The newest save in [SAVE_SLOT] the server has from [game]'s emulator or one it shares with. */
  private suspend fun latestOnServer(game: GameSave): RommSave? =
    client
      .saves(romId = game.romId)
      .filter {
        it.slot == SAVE_SLOT && (it.emulator == game.emulator || it.emulator in game.sharesWith)
      }
      .maxWithOrNull(compareBy({ it.updatedAt }, { it.id }))

  private suspend fun pull(
    game: GameSave,
    server: RommSave,
    local: LocalCopy?,
    emulatorMayRun: Boolean,
  ): SaveSyncResult {
    // When the device has no save, the pull goes where the emulator would keep it, in a folder
    // that exists and can be written.
    val unit = game.unit
    val target =
      local?.file ?: unit.target(server.fileName) ?: return SaveSyncResult.NoFolder(unit.folders())
    val bytes = download(server)
    val replaced = replace(game, target, bytes)
    val written = recordPull(game, server, bytes, replaced, emulatorMayRun)
    return SaveSyncResult.Pulled(written?.file ?: target, server, replaced?.history)
  }

  /**
   * Records [server]'s [bytes] as pulled into [game]'s save, and returns the save there now. While
   * the emulator may run, it can write its old save back as soon as the pull is in place, so the
   * record keeps what the pull put there, not what's there now, and the [replaced] copy it may
   * write back.
   */
  private suspend fun recordPull(
    game: GameSave,
    server: RommSave,
    bytes: ByteArray,
    replaced: Replaced?,
    emulatorMayRun: Boolean,
  ): LocalCopy? {
    val written = game.unit.read()
    if (emulatorMayRun) {
      record(game, contentHash(bytes), server, replaced?.hash)
    } else {
      record(game, written?.hash ?: contentHash(bytes), server)
    }
    return written
  }

  private suspend fun push(game: GameSave, local: LocalCopy): SaveSyncResult.Pushed {
    val save = upload(game, local.name, local.bytes, SAVE_SLOT)
    record(game, local.hash, save)
    return SaveSyncResult.Pushed(local.file, save)
  }

  // A slot upload always becomes the slot's newest save of this emulator, so the record matches the
  // save the next sync finds.
  private suspend fun upload(game: GameSave, name: String, bytes: ByteArray, slot: String?) =
    client.uploadSave(game.romId, name, bytes, game.emulator, slot, overwrite = slot != null)

  /** [save]'s bytes, checked against the hash the server lists. */
  private suspend fun download(save: RommSave): ByteArray {
    staging.mkdirs()
    val staged = Files.createTempFile(staging.toPath(), "${save.id}-", ".part").toFile()
    try {
      client.downloadSave(save.id, staged)
      val bytes = staged.readBytes()
      val expected = save.contentHash
      if (
        expected != null &&
          !md5(bytes).equals(expected, ignoreCase = true) &&
          !contentHash(bytes).equals(expected, ignoreCase = true)
      ) {
        throw IOException("Hash mismatch")
      }
      return bytes
    } finally {
      staged.delete()
    }
  }

  /** The device's save a pull replaced: its [hash], and the [history] copy that holds it. */
  private class Replaced(val hash: String, val history: File)

  /**
   * Writes [bytes] in place of [game]'s save, at [target]. A save already there is copied into the
   * history first, unless [keptAs] already holds it.
   */
  private fun replace(
    game: GameSave,
    target: File,
    bytes: ByteArray,
    keptAs: File? = null,
  ): Replaced? {
    val current = game.unit.read()
    var replaced =
      when {
        current == null -> null
        keptAs != null && contentHash(keptAs.readBytes()) == current.hash ->
          Replaced(current.hash, keptAs)
        else -> Replaced(current.hash, keepDeviceCopy(game, current))
      }
    // What the emulator wrote after the copy above is what the pull replaced, and may write back.
    game.unit.write(current?.file ?: target, bytes, current?.hash) { changed ->
      replaced = Replaced(changed.hash, keepDeviceCopy(game, changed))
    }
    return replaced
  }

  /**
   * Keeps the device's save [local] in [game]'s history, and returns the file. It fails rather than
   * return before the copy is complete.
   */
  private fun keepDeviceCopy(game: GameSave, local: LocalCopy): File =
    keepInHistory(
      history,
      game.key,
      SaveCopy.Device,
      local.name,
      local.bytes,
      clock.now(),
      isSave = true,
      savedAt = local.modifiedAt,
      from = deviceOrigin(game, local.hash),
    )

  /**
   * Keeps the server's [save], whose bytes are [bytes], in [game]'s history, as [keepDeviceCopy].
   */
  private fun keepServerCopy(game: GameSave, save: RommSave, bytes: ByteArray): File =
    keepInHistory(
      history,
      game.key,
      SaveCopy.Server,
      save.fileName,
      bytes,
      clock.now(),
      isSave = true,
      savedAt = save.updatedAt,
      from = originOf(save),
    )

  /**
   * The device [game]'s save with [hash] came from: where it last synced from, while it's the save
   * that synced, else this device, which changed it since.
   */
  private fun deviceOrigin(game: GameSave, hash: String): SaveOrigin {
    if (recordFile(game).read()?.localHash != hash) return SaveOrigin.ThisDevice
    return JsonFile(statusFile(game), StoredStatus.serializer()).read()?.origin?.toOrigin()
      ?: SaveOrigin.ThisDevice
  }

  private suspend fun record(
    game: GameSave,
    localHash: String,
    server: RommSave,
    replacedHash: String? = null,
  ) {
    recordFile(game)
      .write(
        SyncRecord(
          localHash = localHash,
          serverSaveId = server.id,
          serverUpdatedAt = server.updatedAt.toEpochMilliseconds(),
          replacedHash = replacedHash,
        ),
      )
  }

  private fun recordFile(game: GameSave) =
    JsonFile(File(records, "${game.key}.json"), SyncRecord.serializer())
}

/**
 * Keeps [bytes], [origin]'s copy of a file named [name], in the history folder [history] of a
 * [SaveSync], among the copies of the game and save owner [key] names, as kept at [now]. Returns
 * the file. It fails rather than return before the copy and what's known of it are complete.
 *
 * @param isSave whether the file is the save of [key], so a restore can put it in place of the
 *   save, rather than another of the game's files, such as a save state.
 * @param savedAt when the copy was saved, when known: when it last changed on the device, or
 *   reached the server.
 * @param from the device the copy came from, when known.
 */
internal fun keepInHistory(
  history: File,
  key: String,
  origin: SaveCopy,
  name: String,
  bytes: ByteArray,
  now: Instant,
  isSave: Boolean,
  savedAt: Instant? = null,
  from: SaveOrigin? = null,
): File {
  val folder = File(history, key).apply { mkdirs() }
  val prefix = "${now.toEpochMilliseconds()}-${origin.name.lowercase()}-"
  var file = File(folder, prefix + name)
  var n = 1
  while (file.exists()) file = File(folder, "$prefix${n++}-$name")
  Files.write(file.toPath(), bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.SYNC)
  JsonFile(aboutFile(file), KeptAbout.serializer())
    .write(KeptAbout(savedAt?.toEpochMilliseconds(), from?.let(StoredOrigin::of), isSave))
  return file
}

/** Where the history notes what it knows of its copy [kept]: in a folder beside the copies. */
private fun aboutFile(kept: File) = File(kept.parentFile, "$ABOUT_FOLDER/${kept.name}.json")

private const val ABOUT_FOLDER = "about"

/**
 * What the history knows of a copy it kept, with times in milliseconds since the epoch. A copy kept
 * before the history noted this has none, and [keptAsSave] tells whether it's a save.
 */
@Serializable
private data class KeptAbout(
  val savedAt: Long? = null,
  val from: StoredOrigin? = null,
  val isSave: Boolean = false,
)

/**
 * A copy in the history, as [keepInHistory] named it: `<epoch millis>-<origin>-<name>`, in the
 * folder of the save's owner, or null for a file it didn't keep.
 */
private class KeptName(val owner: String, val keptAt: Instant, val copy: SaveCopy, val name: String)

private fun keptName(file: File): KeptName? {
  val owner = file.parentFile?.name?.substringAfter('-', missingDelimiterValue = "") ?: return null
  val (stamp, origin, name) = file.name.split('-', limit = 3).takeIf { it.size == 3 } ?: return null
  val keptAt = Instant.fromEpochMilliseconds(stamp.toLongOrNull() ?: return null)
  val copy = SaveCopy.entries.find { it.name.lowercase() == origin } ?: return null
  return KeptName(owner, keptAt, copy, name)
}

/**
 * Whether the history kept the copy [kept] as a save, which a restore can put in place of one, as
 * its [about] note says. A copy kept before the history wrote notes has none, and then it's a save
 * when save sync kept it, which tells from where it is and its name:
 * - Only save sync keeps copies in a folder other than the built-in session's.
 * - In the built-in session's, adopting a local game also kept every file of the game's folder, as
 *   a device copy. Save sync's copies there are the server's, or the device's save memory, which
 *   the session names `.srm`. The adopted save states, their pictures, backups and core files
 *   aren't saves. An adopted save memory file has a name like save sync's copy, and it's a save
 *   too: the local game's.
 *
 * The note isn't written here for a copy without one: the history lists copies without waiting for
 * a sync, so a note written here could take the place of the one a copy being kept is about to get.
 */
private fun keptAsSave(kept: KeptName, about: KeptAbout?): Boolean =
  when {
    about != null -> about.isSave
    kept.owner != BUILT_IN_APP -> true
    kept.copy == SaveCopy.Server -> true
    else -> kept.name.endsWith(BuiltInSaves.SAVE_RAM_EXTENSION)
  }

private fun readAbout(kept: File): KeptAbout? =
  JsonFile(aboutFile(kept), KeptAbout.serializer()).read()

/** Whether the history kept [kept] as a save, as [keptAsSave] tells. */
private fun isKeptSave(kept: File): Boolean {
  if (!kept.isFile) return false
  val name = keptName(kept) ?: return false
  return keptAsSave(name, readAbout(kept))
}

/**
 * The copies of the ROM [romId]'s files kept in [history], the history folder of a [SaveSync], for
 * every emulator, newest first: its saves, and its other files, which [KeptSave.isSave] tells
 * apart.
 */
fun keptSaves(history: File, romId: Long): List<KeptSave> =
  history
    .listFiles { file -> file.isDirectory && file.name.startsWith("$romId-") }
    .orEmpty()
    .flatMap { folder ->
      val emulator = folder.name.removePrefix("$romId-")
      folder
        .listFiles { file -> file.isFile }
        .orEmpty()
        .mapNotNull { file ->
          val kept = keptName(file) ?: return@mapNotNull null
          val about = readAbout(file)
          KeptSave(
            path = file.path,
            keptAt = kept.keptAt,
            copy = kept.copy,
            emulator = emulator,
            sizeBytes = file.length(),
            name = kept.name,
            savedAt = about?.savedAt?.let(Instant::fromEpochMilliseconds) ?: kept.keptAt,
            from =
              about?.from?.toOrigin()
                ?: SaveOrigin.ThisDevice.takeIf { kept.copy == SaveCopy.Device },
            isSave = keptAsSave(kept, about),
          )
        }
    }
    .sortedByDescending { it.keptAt }

/**
 * What the launcher last synced for a game: the device's save with hash [localHash], and the
 * server's save [serverSaveId], last changed at [serverUpdatedAt] in epoch milliseconds. A null
 * [localHash] means the device's save changed since, whatever it holds, as after a restore that
 * didn't reach the server. [replacedHash] is the hash of the copy the last pull or restore
 * replaced, when the emulator may still have been running then.
 */
@Serializable
internal data class SyncRecord(
  val localHash: String?,
  val serverSaveId: Long,
  val serverUpdatedAt: Long,
  val replacedHash: String? = null,
)

private fun SyncRecord?.matches(server: RommSave): Boolean =
  this != null &&
    serverSaveId == server.id &&
    serverUpdatedAt == server.updatedAt.toEpochMilliseconds()

/** Where one of a game's saves on this device stands with the server, as of its latest sync. */
data class SaveStatus(
  /** The emulator the server files the save under. */
  val emulator: String,
  val state: SaveState,
  /** When the save last synced, or tried to. */
  val checkedAt: Instant,
  /** When the device's save and the server's were last the same, or null when they never were. */
  val syncedAt: Instant?,
  /** The device the save on this device came from, as of [syncedAt], or null when unknown. */
  val origin: SaveOrigin?,
  /** The server's save that was the same as the device's, as of [syncedAt], or null. */
  val serverSaveId: Long? = null,
)

/** How a save's latest sync ended. */
sealed interface SaveState {
  /** The device and the server hold the same save. */
  data object Synced : SaveState

  /** The server has a newer save, which the next launch takes. */
  data object ServerNewer : SaveState

  /** Both copies changed, and the next launch asks which to keep. */
  data object Conflict : SaveState

  /** The server has a save the device has no folder for yet. */
  data object NoFolder : SaveState

  /** The sync failed, for [reason] when known, such as when the server is out of reach. */
  data class NotSynced(val reason: String?) : SaveState
}

/** The device a save came from. */
sealed interface SaveOrigin {
  data object ThisDevice : SaveOrigin

  /** Another device, by the [name] the server gives it, or null when it gives none. */
  data class OtherDevice(val name: String?) : SaveOrigin
}

/** Where [SaveSync] notes each save's status, within its records. */
private const val STATUS_FOLDER = "status"

/** A [SaveStatus] as a file keeps it, with times in milliseconds since the epoch. */
@Serializable
private data class StoredStatus(
  val emulator: String,
  val state: StoredState,
  val reason: String? = null,
  val checkedAt: Long,
  val syncedAt: Long? = null,
  val origin: StoredOrigin? = null,
  val serverSaveId: Long? = null,
) {
  fun toStatus() =
    SaveStatus(
      emulator = emulator,
      state =
        when (state) {
          StoredState.Synced -> SaveState.Synced
          StoredState.ServerNewer -> SaveState.ServerNewer
          StoredState.Conflict -> SaveState.Conflict
          StoredState.NoFolder -> SaveState.NoFolder
          StoredState.NotSynced -> SaveState.NotSynced(reason)
        },
      checkedAt = Instant.fromEpochMilliseconds(checkedAt),
      syncedAt = syncedAt?.let(Instant::fromEpochMilliseconds),
      origin = origin?.toOrigin(),
      serverSaveId = serverSaveId,
    )
}

private enum class StoredState {
  Synced,
  ServerNewer,
  Conflict,
  NoFolder,
  NotSynced;

  companion object {
    fun of(state: SaveState) =
      when (state) {
        SaveState.Synced -> Synced
        SaveState.ServerNewer -> ServerNewer
        SaveState.Conflict -> Conflict
        SaveState.NoFolder -> NoFolder
        is SaveState.NotSynced -> NotSynced
      }
  }
}

@Serializable
private data class StoredOrigin(val thisDevice: Boolean, val name: String? = null) {
  fun toOrigin() = if (thisDevice) SaveOrigin.ThisDevice else SaveOrigin.OtherDevice(name)

  companion object {
    fun of(origin: SaveOrigin) =
      when (origin) {
        SaveOrigin.ThisDevice -> StoredOrigin(thisDevice = true)
        is SaveOrigin.OtherDevice -> StoredOrigin(thisDevice = false, origin.name)
      }
  }
}
