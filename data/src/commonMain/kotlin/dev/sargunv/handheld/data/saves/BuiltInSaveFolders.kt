package dev.sargunv.handheld.data.saves

import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.downloads.launchFile
import dev.sargunv.handheld.domain.Adoption
import dev.sargunv.handheld.domain.PerGameState
import dev.sargunv.handheld.domain.saves.BuiltInSaves
import java.io.File
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The built-in session's save folders, one for each game ([BuiltInSaves]). When a local game
 * becomes a ROM, its folder becomes the ROM's, so its saves sync from then on. When the ROM's
 * folder holds saves already, those stay the ROM's, and the local game's files go to the ROM's save
 * history, as a conflict's other copy does. Neither copy is lost. Of those files, only the local
 * game's save memory is a save, which a restore can put in place of the ROM's: its save states,
 * their pictures, backups and its core's own files stay in the history, but don't restore. The save
 * memory is named after the file the session launches ([launchFile]), which for a folder is one of
 * its files. When a folder has none, its local saves wait in their folder.
 *
 * @param history finds the signed-in account's [SaveSync] history, or null when signed out. A local
 *   game's saves stay in its folder until there's a history to keep them in.
 */
class BuiltInSaveFolders(
  val saves: BuiltInSaves,
  private val clock: Clock = Clock.System,
  private val history: suspend () -> File?,
) : PerGameState {
  override suspend fun adopt(adoptions: List<Adoption>): List<Adoption> =
    withContext(Dispatchers.IO) {
      // What's left of one that fails stays in the local folder for the next adopt.
      adoptions.filterNot {
        try {
          adopt(it)
        } catch (e: IOException) {
          log.w(e) { "Couldn't hand ${it.local}'s saves to ${it.rom}" }
          false
        }
      }
    }

  /**
   * Hands [adoption]'s saves to its ROM. Returns false when they wait in the local folder: for a
   * history, or for a file to launch that tells which of them is the save.
   */
  private suspend fun adopt(adoption: Adoption): Boolean {
    val local = File(saves.folderOf(adoption.local))
    if (!local.isDirectory) return true
    val own = File(saves.folderOf(adoption.rom))
    val files = filesIn(local)
    if (files.isNotEmpty() && (!own.exists() || own.isDirectory && filesIn(own).isEmpty())) {
      // An empty folder, such as one a launch canceled at the save choice left, holds no saves.
      if (own.exists() && !deleteEmptyFolders(own)) throw IOException("$own isn't empty")
      own.parentFile?.mkdirs()
      // Both are in the app's files, so the move is one step, or nothing moves.
      if (!local.renameTo(own)) throw IOException("Couldn't move $local to $own")
    } else if (files.isNotEmpty()) {
      val history = history() ?: return false
      // The session names save memory after the file it launches, which for a folder is one of its
      // files. Without one, which file is the save can't be told, so they all wait in the folder.
      val launched = launchFile(adoption.local.path) ?: return false
      val now = clock.now()
      val saveRam = File(saves.saveRamOf(local.path, launched))
      for (file in files) {
        // The history is one folder, so a file in a subfolder is named for its path.
        val name = file.relativeTo(local).invariantSeparatorsPath.replace('/', '_')
        keepInHistory(
          history,
          builtInHistoryKey(adoption.rom.romId),
          SaveCopy.Device,
          name,
          file.readBytes(),
          now,
          isSave = file == saveRam,
          savedAt = Instant.fromEpochMilliseconds(file.lastModified()),
        )
        if (!file.delete()) throw IOException("Couldn't delete $file")
      }
      // Only the folders go, once empty: a file that appeared since stays for the next adopt.
      if (!deleteEmptyFolders(local)) return false
    } else if (!deleteEmptyFolders(local)) {
      return false
    }
    pruneEmpty(local.parentFile)
    return true
  }

  /** Deletes [folder] and the folders above it, up to the local games' own, while they're empty. */
  private fun pruneEmpty(folder: File?) {
    val root = File(saves.localRoot).absoluteFile
    var current = folder?.absoluteFile
    while (current != null && current != root && current.startsWith(root)) {
      if (current.list()?.isEmpty() != true || !current.delete()) return
      current = current.parentFile
    }
  }

  /** Deletes [folder] and the folders in it, but no file. Returns whether [folder] is gone. */
  private fun deleteEmptyFolders(folder: File): Boolean {
    folder.walkBottomUp().filter { it.isDirectory }.forEach { it.delete() }
    return !folder.exists()
  }

  private fun filesIn(folder: File): List<File> = folder.walkTopDown().filter { it.isFile }.toList()
}

private val log = Logger.withTag("BuiltInSaveFolders")
