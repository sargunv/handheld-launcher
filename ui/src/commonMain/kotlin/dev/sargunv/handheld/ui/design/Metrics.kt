package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The size of the screen the design is drawn at: an upper screen of 960 by 540, the Thor's at twice
 * the density. A taller or narrower screen scales from there.
 */
internal val ReferenceHeight = 540.dp

/** The narrowest a screen lays out at; a narrower one scales down to it. */
private val MinimumWidth = 600.dp

/**
 * How much bigger than the reference everything draws on a screen of [width] by [height]. A screen
 * scales to fit 540 high, or 600 wide if that's smaller, so every screen shows about as much as the
 * reference. It never drops under 0.8, so text stays readable on a landscape phone, which then
 * shows less.
 */
fun designScale(width: Dp, height: Dp): Float =
  minOf(height / ReferenceHeight, width / MinimumWidth).coerceIn(0.8f, 4f)

/**
 * The sizes that follow from the screen's size, after [designScale]: margins, cover heights and how
 * wide a grid's cells are. [width] and [height] are the screen's, in the design's scaled units.
 */
@Immutable
class DesignMetrics internal constructor(val width: Dp, val height: Dp) {
  /** A screen short enough, such as a landscape phone's, that the covers shrink. */
  val isShort: Boolean
    get() = height < 500.dp

  /** A screen narrow enough, such as the lower one, that the margins tighten. */
  val isNarrow: Boolean
    get() = width < 720.dp

  // How the covers scale with the room: 1 at the reference height, smaller on a short screen.
  private val coverScale = ((height.value - 120f) / 420f).coerceIn(0.7f, 1.2f)

  /** The space between a page's content and the screen's sides. */
  val pageMargin: Dp
    get() = if (isNarrow) 28.dp else 40.dp

  /**
   * The space between a list's rows and the screen's sides, so the text in the rows lines up with
   * the [pageMargin].
   */
  val listMargin: Dp
    get() = pageMargin - RowInset

  /** The space above a page's header. */
  val pageTop: Dp
    get() = if (isShort) 14.dp else 26.dp

  /** A cover on a shelf, and in a grid of one platform's games, whose covers are one shape. */
  val shelfCoverHeight: Dp = 150.dp * coverScale

  /** A cover in a grid of mixed shapes. */
  val gridCoverHeight: Dp = 136.dp * coverScale

  /** A collection's stack of covers on a shelf, smaller than the games', as a box of boxes. */
  val stackHeight: Dp = 112.dp * coverScale

  /** The cover on a game's page. */
  val pageCoverHeight: Dp = 300.dp * coverScale

  /** A cover on the lower screen, which describes the focused game. */
  val lowerCoverHeight: Dp = 220.dp

  /** A cover on a [CoverShelf], such as a platform's games played lately on the lower screen. */
  val lowerShelfCoverHeight: Dp = 92.dp

  /** A [PlatformBand], its hardware large along the top of the lower screen. */
  val platformBandHeight: Dp = 196.dp

  /** A QR code to open on a phone, such as the sign-in's. */
  val qrCodeSize: Dp = 184.dp * coverScale

  /** The widest a form's fields and rows get, such as the sign-in's. */
  val formWidth: Dp
    get() = 560.dp

  /** A platform's tile. */
  val tileWidth: Dp = 168.dp

  /** A platform's tile, which has room for a picture of its hardware over its name. */
  val platformTileHeight: Dp
    get() = if (isShort) 112.dp else 124.dp

  /** The room under a named shelf's front for the focused cover's label. */
  val coverLabelHeight: Dp
    get() = 54.dp

  /** The room a lifted item takes over its place, so a list's edge doesn't clip it. */
  val liftRoom: Dp
    get() = 16.dp

  /** The height of the button hints along the bottom. */
  val hintBarHeight: Dp
    get() = 44.dp
}

/** The spacing scale. Screens space things with these, never with a number of their own. */
object Space {
  /** Between a label and its value, or lines of one item. */
  val xxs: Dp = 2.dp
  val xs: Dp = 4.dp
  val s: Dp = 8.dp
  val m: Dp = 12.dp
  /** Between covers or tiles in a row. */
  val l: Dp = 18.dp
  val xl: Dp = 24.dp
  /** Between a page's sections. */
  val xxl: Dp = 40.dp
}

/** The shapes. Covers keep their art's own corners, nearly square. */
object Shapes {
  /** Buttons, tiles, rows and fields. */
  val control: Shape = RoundedCornerShape(6.dp)

  /** Dialogs and menus. */
  val panel: Shape = RoundedCornerShape(10.dp)

  /** Covers, art and placeholders for them. */
  val cover: Shape = RoundedCornerShape(2.dp)

  /** Button glyphs and toggles. */
  val pill: Shape = RoundedCornerShape(50)

  /** Marks on covers. */
  val dot: Shape = CircleShape
}
