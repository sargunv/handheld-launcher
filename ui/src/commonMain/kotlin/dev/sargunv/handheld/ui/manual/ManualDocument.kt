package dev.sargunv.handheld.ui.manual

import androidx.compose.ui.graphics.ImageBitmap
import java.io.File
import java.io.IOException

/**
 * A manual's PDF, open for reading a page at a time. Each platform draws its pages with what it
 * has: Android's own PDF renderer, and PDFBox on the desktop. Its calls read the file, so they run
 * off the main thread, and only from the one coroutine that opened it and will close it, so one at
 * a time and never once it's closed.
 */
internal interface ManualDocument : AutoCloseable {
  val pageCount: Int

  /** The width of page [index] over its height. */
  fun aspect(index: Int): Float

  /** Page [index], drawn [width] pixels wide on white. */
  fun render(index: Int, width: Int): ImageBitmap
}

/**
 * Opens the PDF [file].
 *
 * @throws IOException when it isn't a PDF this platform can read.
 */
internal expect fun openManualDocument(file: File): ManualDocument
