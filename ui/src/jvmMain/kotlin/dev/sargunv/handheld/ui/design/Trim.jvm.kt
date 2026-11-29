package dev.sargunv.handheld.ui.design

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.IRect

internal actual fun Bitmap.trimmed(): Bitmap {
  val pixels = IntArray(width * height) { getColor(it % width, it / width) }
  val bounds = drawnBounds(pixels, width, height) ?: return this
  if (bounds.width == width && bounds.height == height) return this
  val cropped = Bitmap()
  val subset = IRect.makeXYWH(bounds.left, bounds.top, bounds.width, bounds.height)
  return if (extractSubset(cropped, subset)) cropped else this
}
