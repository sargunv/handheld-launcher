package dev.sargunv.handheld.launch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.achievements.toGameAchievements
import dev.sargunv.handheld.achievements.unavailable
import dev.sargunv.handheld.data.settings.Settings
import dev.sargunv.handheld.data.settings.SettingsStore
import dev.sargunv.handheld.data.writeAtomically
import dev.sargunv.handheld.domain.saves.BuiltInSaves
import dev.sargunv.handheld.session.CapturedFrame
import dev.sargunv.handheld.session.GameSession
import dev.sargunv.handheld.session.SessionException
import dev.sargunv.handheld.ui.play.GameAchievements
import dev.sargunv.handheld.ui.play.QuickMenuSession
import dev.sargunv.handheld.ui.play.StateSlot
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * The quick menu's hold on a game in the built-in session, named [title]: its save states, one file
 * per slot in [statePaths], each with a picture of the game beside it, the session's speed, its
 * achievements, which the lower screen reads too, and the app's settings, in [store].
 *
 * @param session the running session, or null once it has stopped.
 * @param hardcore whether the session started in hardcore.
 */
internal class SessionQuickMenu(
  private val session: () -> GameSession?,
  override val title: String,
  private val statePaths: List<String>,
  hardcore: Boolean,
  override val achievementsOn: Boolean,
  private val store: SettingsStore,
  private val onResume: () -> Unit,
  private val onQuit: () -> Unit,
) : QuickMenuSession {
  override var hardcore by mutableStateOf(hardcore)
    private set

  override val settings: StateFlow<Settings>
    get() = store.settings

  override fun updateSettings(change: (Settings) -> Settings) = store.update(change)

  /**
   * Ends hardcore for the rest of the session, which RetroAchievements allows mid-game. Only the
   * next start plays in hardcore again.
   */
  fun leaveHardcore() {
    if (!hardcore) return
    hardcore = false
    session()?.leaveHardcore()
  }

  override suspend fun achievements(): GameAchievements =
    withContext(Dispatchers.IO) {
      try {
        session()?.achievements()?.toGameAchievements() ?: GameAchievements.Off
      } catch (e: SessionException) {
        log.w(e) { "can't read the achievements" }
        GameAchievements.Failed(unavailable(e.label()))
      }
    }

  override suspend fun slots(): List<StateSlot> =
    withContext(Dispatchers.IO) {
      statePaths.mapIndexed { index, path ->
        val state = File(path)
        if (!state.isFile) return@mapIndexed StateSlot(index + 1)
        val thumbnail = BitmapFactory.decodeFile(BuiltInSaves.thumbnailOf(path))
        StateSlot(
          index + 1,
          savedAt = Instant.fromEpochMilliseconds(state.lastModified()),
          thumbnail = thumbnail?.asImageBitmap(),
        )
      }
    }

  override suspend fun saveState(slot: Int): String? =
    withContext(Dispatchers.IO) {
      val path = statePaths[slot - 1]
      val running = session() ?: return@withContext STOPPED
      try {
        File(path).parentFile?.mkdirs()
        running.saveState(path)
      } catch (e: SessionException) {
        log.e(e) { "can't save a state to $path" }
        return@withContext e.label()
      }
      // The picture comes second: a state without one still loads.
      val thumbnail = File(BuiltInSaves.thumbnailOf(path))
      try {
        val frame = running.captureFrame()
        if (frame == null) thumbnail.delete() else writePng(frame, thumbnail)
      } catch (e: Exception) {
        log.w(e) { "can't keep a picture of the state in $path" }
        thumbnail.delete()
      }
      null
    }

  override suspend fun loadState(slot: Int): String? =
    withContext(Dispatchers.IO) {
      val path = statePaths[slot - 1]
      val running = session() ?: return@withContext STOPPED
      try {
        running.loadState(path)
        null
      } catch (e: SessionException) {
        log.e(e) { "can't load the state in $path" }
        e.label()
      }
    }

  override fun setFastForward(on: Boolean) {
    session()?.setFastForward(if (on) FAST_FORWARD_SPEED else 1u)
  }

  override fun resume() = onResume()

  override fun quit() = onQuit()

  /** Writes [frame] to [file] as a PNG, replacing it only once the new one is whole. */
  private fun writePng(frame: CapturedFrame, file: File) {
    val bitmap =
      Bitmap.createBitmap(frame.width.toInt(), frame.height.toInt(), Bitmap.Config.ARGB_8888)
    // ARGB_8888's bytes are in R, G, B, A order, as the frame's are.
    bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(frame.pixels))
    val png = ByteArrayOutputStream()
    try {
      if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, png)) throw IOException("not encoded")
    } finally {
      bitmap.recycle()
    }
    writeAtomically(file, png.toByteArray())
  }

  private companion object {
    /** How many times its own speed a game runs while fast forward is on. */
    const val FAST_FORWARD_SPEED = 4u
  }
}

private val log = Logger.withTag("SessionQuickMenu")

private const val STOPPED = "Game stopped"

/** What the player reads when the session fails. */
internal fun SessionException.label(): String =
  when (this) {
    is SessionException.AlreadyActive -> "Another game is running"
    is SessionException.Core -> "Can't load the core"
    is SessionException.ContentRequired -> "Core needs a game"
    is SessionException.ReadContent -> "Can't read the game"
    is SessionException.LoadGame -> "Core can't load the game"
    is SessionException.Archive -> "Can't open the zip"
    is SessionException.NoContentInArchive -> "No game in the zip"
    is SessionException.ReadSaveRam -> "Can't read the save"
    is SessionException.Gl -> "Can't set up OpenGL"
    is SessionException.Vulkan -> "Can't set up Vulkan"
    is SessionException.NoWindowOutput -> "No window output"
    is SessionException.UnsupportedWindow -> "Window not supported"
    is SessionException.Stopped -> STOPPED
    is SessionException.StatesUnsupported,
    is SessionException.StatesNotPersistent -> "Can't save states"
    is SessionException.Serialize -> "Save state failed"
    is SessionException.Unserialize -> "Load state failed"
    is SessionException.Hardcore -> "No loading states in hardcore"
    is SessionException.Io -> "File error"
  }
