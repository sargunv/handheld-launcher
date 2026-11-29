package dev.sargunv.handheld.ui.screens

import dev.sargunv.handheld.ui.fakeRomm
import dev.sargunv.handheld.ui.json
import dev.sargunv.handheld.ui.page
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts

/**
 * A RomM server with [FakeLibrary] on it, which only this process can reach. Its sync answers once
 * [syncs] completes. A device sign-in gets a code that's never approved.
 *
 * Downloads: [FakeLibrary.Godzilla]'s file isn't there, so its download fails, and
 * [FakeLibrary.Burnout]'s stops at [DownloadedPart] of its file and waits there.
 */
internal fun fakeServer(
  scope: CoroutineScope,
  syncs: CompletableDeferred<Unit> = CompletableDeferred(Unit),
): () -> HttpClientEngine {
  val roms = FakeLibrary.roms.associateBy { it.id.toLong() }
  val files = FakeLibrary.roms.associateBy { it.fileId.toLong() }
  return fakeRomm { path, request ->
    val segments = path.split('/')
    when {
      path == "auth/device/init" ->
        return@fakeRomm json(
          """{"device_code": "secret", "user_code": "K7PX4QMD",
          "verification_path": "/pair/device",
          "verification_path_complete": "/pair/device?user_code=K7PX4QMD", "expires_in": 900,
          "interval": 5}""",
          HttpStatusCode.Created,
        )
      path == "auth/device/token" ->
        return@fakeRomm json("""{"detail": "authorization_pending"}""", HttpStatusCode.BadRequest)
      // The manual, which RomM serves from its resources rather than the API.
      request.url.encodedPath.endsWith("/manual/${FakeLibrary.AdvanceWars.id}.pdf") ->
        return@fakeRomm respond(Manual, HttpStatusCode.OK)
      segments.size == 5 && segments[0] == "roms" && segments[2] == "files" -> {
        val rom = files[segments[1].toLongOrNull()]
        return@fakeRomm when (rom) {
          FakeLibrary.Burnout ->
            respond(
              heldDownload(scope, rom.sizeBytes),
              HttpStatusCode.OK,
              headersOf(HttpHeaders.ContentLength, rom.sizeBytes.toString()),
            )
          else -> respondError(HttpStatusCode.NotFound)
        }
      }
      segments.size == 3 && segments[0] == "saves" && segments[2] == "content" ->
        return@fakeRomm respond(ByteArray(65536), HttpStatusCode.OK)
      path == "saves" && request.method == HttpMethod.Post ->
        return@fakeRomm json(FakeLibrary.UploadedSaveJson)
    }
    syncs.await()
    json(
      when {
        path == "users/me" -> FakeLibrary.userJson
        path == "platforms" ->
          FakeLibrary.platforms.joinToString(prefix = "[", postfix = "]") { platform ->
            platform.json(FakeLibrary.roms.count { it.platform == platform })
          }
        path == "roms" ->
          if (request.url.parameters["last_played"] == "true") {
            page(
              FakeLibrary.roms
                .filter { it.lastPlayed != null }
                .sortedBy { it.lastPlayed }
                .map { it.json() },
            )
          } else {
            page(FakeLibrary.roms.map { it.json() })
          }
        path == "roms/identifiers" ->
          FakeLibrary.roms.joinToString(prefix = "[", postfix = "]") {
            it.id.toString()
          }
        segments.size == 2 && segments[0] == "roms" ->
          roms[segments[1].toLongOrNull()]?.json()
            ?: return@fakeRomm respondError(HttpStatusCode.NotFound)
        path == "collections" ->
          FakeLibrary.collections.joinToString(prefix = "[", postfix = "]") { it.json() }
        path == "collections/smart" -> "[]"
        path == "saves" ->
          FakeLibrary.savesJson(request.url.parameters["rom_id"]?.toLongOrNull() ?: -1)
        path == "firmware" -> "[]"
        segments.size == 3 && segments[0] == "devices" && segments[2] == "installs" -> "[]"
        else -> return@fakeRomm respondError(HttpStatusCode.NotFound)
      },
    )
  }
}

/** How much of [FakeLibrary.Burnout]'s file comes before its download stops: 42%, rounded down. */
internal const val DownloadedPart = 0.425

/** A file of [size] bytes that sends [DownloadedPart] of itself and then nothing more. */
private fun heldDownload(scope: CoroutineScope, size: Long): ByteReadChannel =
  scope
    .writer(Dispatchers.IO) {
      val chunk = ByteArray(64 * 1024)
      var left = (size * DownloadedPart).toLong()
      while (left > 0) {
        val n = minOf(left, chunk.size.toLong()).toInt()
        channel.writeFully(chunk, 0, n)
        left -= n
      }
      channel.flush()
      awaitCancellation()
    }
    .channel

/** [FakeLibrary.AdvanceWars]'s manual: a few pages of a booklet. */
private val Manual: ByteArray by lazy {
  PDDocument().use { document ->
    val bold = PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD)
    val regular = PDType1Font(Standard14Fonts.FontName.HELVETICA)
    val pages =
      listOf(
        "Advance Wars" to listOf("Instruction booklet"),
        "Contents" to listOf("Getting started", "Controls", "Field training", "Units", "War room"),
        "Controls" to listOf("A  Select a unit", "B  Cancel", "L  Next unit", "R  Unit info"),
        "Units" to listOf("Infantry", "Mech", "Recon", "Tank", "Artillery", "Bomber"),
        "Commanding officers" to listOf("Andy", "Max", "Sami", "Olaf", "Grit"),
        "War room" to listOf("Each map is scored on speed, power and technique."),
      )
    for ((title, lines) in pages) {
      // A Game Boy Advance booklet's shape.
      val page = PDPage(PDRectangle(360f, 252f))
      document.addPage(page)
      PDPageContentStream(document, page).use {
        it.addRect(16f, 16f, 328f, 220f)
        it.stroke()
        it.beginText()
        it.setFont(bold, 20f)
        it.newLineAtOffset(32f, 200f)
        it.showText(title)
        it.setFont(regular, 12f)
        for (line in lines) {
          it.newLineAtOffset(0f, -22f)
          it.showText(line)
        }
        it.endText()
      }
    }
    ByteArrayOutputStream().also(document::save).toByteArray()
  }
}
