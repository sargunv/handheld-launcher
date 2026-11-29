package dev.sargunv.handheld.ui.design

import android.graphics.Bitmap

internal actual fun Bitmap.trimmed(): Bitmap {
  val pixels = IntArray(width * height)
  getPixels(pixels, 0, width, 0, 0, width, height)
  val bounds = drawnBounds(pixels, width, height) ?: return this
  if (bounds.width == width && bounds.height == height) return this
  return Bitmap.createBitmap(this, bounds.left, bounds.top, bounds.width, bounds.height)
}
