package dev.sargunv.handheld.ui.manual

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.IOException

internal actual fun openManualDocument(file: File): ManualDocument {
  val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  val renderer =
    try {
      PdfRenderer(descriptor)
    } catch (e: Exception) {
      descriptor.close()
      // A password or a security scheme the renderer can't open makes it unreadable, like a file
      // that isn't a PDF.
      if (e is SecurityException) throw IOException("Manual is protected", e)
      throw e
    }
  return AndroidManual(renderer)
}

/** A manual that Android's [PdfRenderer] draws, which opens one page at a time. */
private class AndroidManual(private val renderer: PdfRenderer) : ManualDocument {
  override val pageCount: Int = renderer.pageCount

  override fun aspect(index: Int): Float =
    renderer.openPage(index).use { it.width.toFloat() / it.height }

  override fun render(index: Int, width: Int): ImageBitmap =
    renderer.openPage(index).use { page ->
      val height = (width.toLong() * page.height / page.width).toInt().coerceAtLeast(1)
      val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      // A PDF's page is drawn on paper, white, which the renderer leaves transparent.
      bitmap.eraseColor(OPAQUE_WHITE)
      page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
      bitmap.asImageBitmap()
    }

  override fun close() = renderer.close()
}

/** Opaque white as an ARGB int. */
private const val OPAQUE_WHITE = -1
