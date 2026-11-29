package dev.sargunv.handheld.ui.design

import androidx.compose.ui.unit.IntRect
import coil3.Bitmap
import coil3.size.Size
import coil3.transform.Transformation

/**
 * Crops a picture to what it draws, without the clear margin around it, so hardware drawn small in
 * its square fills as much of a tile as hardware drawn large.
 */
internal object TrimMargin : Transformation() {
  override val cacheKey: String = "trim-margin"

  override suspend fun transform(input: Bitmap, size: Size): Bitmap = input.trimmed()
}

/** This bitmap cropped to the pixels it draws, or itself when it draws none or all of them. */
internal expect fun Bitmap.trimmed(): Bitmap

/** The bounds of the pixels drawn in [argb], a [width] by [height] picture, or null for none. */
internal fun drawnBounds(argb: IntArray, width: Int, height: Int): IntRect? {
  var left = width
  var top = height
  var right = -1
  var bottom = -1
  for (y in 0 until height) {
    for (x in 0 until width) {
      if (argb[y * width + x] ushr 24 > DrawnAlpha) {
        if (x < left) left = x
        if (x > right) right = x
        if (y < top) top = y
        if (y > bottom) bottom = y
      }
    }
  }
  return if (right < left) null else IntRect(left, top, right + 1, bottom + 1)
}

/** The alpha over which a pixel counts as drawn, out of 255. */
private const val DrawnAlpha = 16
