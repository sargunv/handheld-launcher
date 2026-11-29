package dev.sargunv.handheld.data.manuals

import dev.sargunv.handheld.data.romm.RommException
import dev.sargunv.handheld.data.romm.RommSession
import dev.sargunv.handheld.domain.Rom
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The games' manuals, the PDFs RomM keeps, downloaded through the signed-in client and kept in
 * [dir], so a manual read once opens offline. A manual that changes on the server has a new URL, so
 * it downloads again.
 */
class Manuals internal constructor(private val dir: File, private val romm: RommSession) {
  private val mutex = Mutex()

  /**
   * [rom]'s manual as a file on the device, downloading it first when it isn't kept yet, or null
   * when RomM has none.
   *
   * @throws RommException when the download fails, or the device isn't signed in.
   * @throws IOException when the file can't be written.
   */
  suspend fun file(rom: Rom): File? {
    val url = rom.manualUrl ?: return null
    val target = File(dir, "${rom.id}-${url.hashCode().toUInt().toString(16)}.pdf")
    return mutex.withLock {
      withContext(Dispatchers.IO) {
        if (target.isFile) return@withContext target
        val client = romm.account?.client ?: throw RommException.Unauthorized(null)
        dir.mkdirs()
        // Older copies of this game's manual give way to the new one.
        dir
          .listFiles { file ->
            file.name.startsWith("${rom.id}-") && !file.name.startsWith(target.name)
          }
          ?.forEach { it.delete() }
        val partial = File(dir, "${target.name}.part")
        client.downloadResource(url, partial)
        if (!partial.renameTo(target)) throw IOException("Couldn't keep the manual")
        target
      }
    }
  }
}
