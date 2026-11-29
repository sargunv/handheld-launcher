package dev.sargunv.handheld.ui.manual

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import kotlinx.coroutines.CancellationException
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer

internal actual fun openManualDocument(file: File): ManualDocument =
  DesktopManual(Loader.loadPDF(file))

/** A manual that PDFBox draws. */
private class DesktopManual(private val document: PDDocument) : ManualDocument {
  private val renderer = PDFRenderer(document)

  override val pageCount: Int = document.numberOfPages

  // Under the document's lock, like every use of it, so closing waits for a page being drawn.
  private var closed = false

  private fun checkOpen() {
    if (closed) throw CancellationException("The manual closed")
  }

  override fun aspect(index: Int): Float =
    synchronized(document) {
      checkOpen()
      val box = document.getPage(index).cropBox
      box.width / box.height
    }

  override fun render(index: Int, width: Int): ImageBitmap =
    synchronized(document) {
      checkOpen()
      val scale = width / document.getPage(index).cropBox.width
      renderer.renderImage(index, scale, ImageType.RGB).toComposeImageBitmap()
    }

  override fun close() =
    synchronized(document) {
      if (!closed) {
        closed = true
        document.close()
      }
    }
}
