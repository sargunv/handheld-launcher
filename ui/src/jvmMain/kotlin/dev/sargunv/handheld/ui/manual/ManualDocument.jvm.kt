package dev.sargunv.handheld.ui.manual

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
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

  override fun aspect(index: Int): Float {
    val box = document.getPage(index).cropBox
    return box.width / box.height
  }

  override fun render(index: Int, width: Int): ImageBitmap {
    val scale = width / document.getPage(index).cropBox.width
    return renderer.renderImage(index, scale, ImageType.RGB).toComposeImageBitmap()
  }

  override fun close() = document.close()
}
