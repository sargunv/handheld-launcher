package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import kotlin.math.floor
import qrcode.raw.ErrorCorrectionLevel
import qrcode.raw.QRCodeProcessor

/**
 * A QR code of [text], such as an address to open on a phone, [size] square. It's dark on a light
 * plate in either theme, since that's what cameras read best, with the quiet margin around the code
 * that readers need.
 *
 * @param description what accessibility services say for it; nothing when null, as when the text it
 *   holds shows beside it.
 */
@Composable
fun QrCode(text: String, size: Dp, modifier: Modifier = Modifier, description: String? = null) {
  val modules = remember(text) { qrModules(text) }
  val plate = DesignColors.Light.raised
  val dark = DesignColors.Light.ink
  Canvas(
    modifier.size(size).clearAndSetSemantics {
      if (description != null) contentDescription = description
    },
  ) {
    drawOutline(Shapes.control.createOutline(this.size, layoutDirection, this), plate)
    val count = modules.size + 2 * QuietModules
    // Whole pixels per module, so the edges between them stay sharp.
    val module = floor(this.size.minDimension / count).coerceAtLeast(1f)
    val origin = (this.size.minDimension - module * modules.size) / 2
    for ((row, line) in modules.withIndex()) {
      for ((column, isDark) in line.withIndex()) {
        if (!isDark) continue
        drawRect(
          dark,
          topLeft = Offset(floor(origin + column * module), floor(origin + row * module)),
          size = Size(module, module),
        )
      }
    }
  }
}

/** The quiet margin around a QR code, in modules, as the standard asks. */
private const val QuietModules = 4

/** Which of [text]'s QR code modules are dark, by row then column. */
private fun qrModules(text: String): List<BooleanArray> =
  QRCodeProcessor(text, ErrorCorrectionLevel.MEDIUM).encode().map { row ->
    BooleanArray(row.size) { row[it].dark }
  }
