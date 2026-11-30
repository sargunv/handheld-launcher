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
    val (width, height) = shownSize(index)
    return width / height
  }

  override fun render(index: Int, width: Int): ImageBitmap {
    val scale = width / shownSize(index).first
    return renderer.renderImage(index, scale, ImageType.RGB).toComposeImageBitmap()
  }

  /** Page [index]'s width and height as it's drawn: its crop box, turned by its rotation. */
  private fun shownSize(index: Int): Pair<Float, Float> {
    val page = document.getPage(index)
    val box = page.cropBox
    return if (page.rotation % 180 == 0) box.width to box.height else box.height to box.width
  }

  override fun close() = document.close()
}
