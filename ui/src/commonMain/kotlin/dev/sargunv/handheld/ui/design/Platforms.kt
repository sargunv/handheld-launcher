package dev.sargunv.handheld.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import dev.sargunv.handheld.domain.platform.PlatformSlug

/**
 * How a platform looks: its hardware's [tone], the shape of its game boxes, and a short name for
 * the band of a cover made for one of its games.
 */
@Immutable
data class PlatformLook(val tone: Color, val boxAspect: Float, val shortName: String? = null) {
  companion object {
    /** For a platform without a look of its own, and for pages of no platform. */
    val Neutral = PlatformLook(Color(0xFF7A756C), 0.75f)

    /** The look of [platform], or [Neutral]. */
    fun of(platform: PlatformSlug?): PlatformLook = platform?.let { Looks[it.value] } ?: Neutral

    /** The widest box shape of any platform's, width over height. */
    val widestBox: Float by lazy { Looks.values.maxOf { it.boxAspect } }
  }
}

// Tones are the hardware's colors; aspects are width over height of the usual retail box or case.
private val Looks: Map<String, PlatformLook> =
  mapOf(
    "nes" to PlatformLook(Color(0xFF8B8984), 0.72f, "NES"),
    "famicom" to PlatformLook(Color(0xFFA8343A), 1.36f, "Famicom"),
    "fds" to PlatformLook(Color(0xFFC9A93A), 0.75f, "Disk System"),
    "snes" to PlatformLook(Color(0xFF8C86AD), 1.38f, "Super NES"),
    "sfam" to PlatformLook(Color(0xFF8C86AD), 0.73f, "Super Famicom"),
    "n64" to PlatformLook(Color(0xFF3C3C46), 1.38f, "Nintendo 64"),
    "64dd" to PlatformLook(Color(0xFF3C3C46), 0.75f, "64DD"),
    "gb" to PlatformLook(Color(0xFFA3A091), 0.98f, "Game Boy"),
    "gbc" to PlatformLook(Color(0xFF6B4A9A), 0.98f, "Game Boy Color"),
    "gba" to PlatformLook(Color(0xFF5A44A8), 0.98f, "Game Boy Advance"),
    "nds" to PlatformLook(Color(0xFF9AA0A8), 0.88f, "Nintendo DS"),
    "3ds" to PlatformLook(Color(0xFF3A5F8A), 0.86f, "Nintendo 3DS"),
    "new-nintendo-3ds" to PlatformLook(Color(0xFF3A5F8A), 0.86f, "New 3DS"),
    "ngc" to PlatformLook(Color(0xFF5B4FB0), 0.71f, "GameCube"),
    "wii" to PlatformLook(Color(0xFFB9BEC4), 0.71f, "Wii"),
    "wiiu" to PlatformLook(Color(0xFF4A6F8F), 0.71f, "Wii U"),
    "switch" to PlatformLook(Color(0xFFC7463B), 0.62f, "Switch"),
    "psx" to PlatformLook(Color(0xFF9A958C), 1.13f, "PlayStation"),
    "ps2" to PlatformLook(Color(0xFF2B3A78), 0.71f, "PlayStation 2"),
    "ps3" to PlatformLook(Color(0xFF2A2A30), 0.81f, "PlayStation 3"),
    "psp" to PlatformLook(Color(0xFF3A3A40), 0.57f, "PSP"),
    "psvita" to PlatformLook(Color(0xFF33363D), 0.75f, "PS Vita"),
    "genesis" to PlatformLook(Color(0xFF2E2E33), 0.71f, "Genesis"),
    "sms" to PlatformLook(Color(0xFF8A2B2B), 0.71f, "Master System"),
    "gamegear" to PlatformLook(Color(0xFF34343A), 0.73f, "Game Gear"),
    "segacd" to PlatformLook(Color(0xFF34343C), 1.0f, "Sega CD"),
    "sega32" to PlatformLook(Color(0xFF3A3A40), 0.71f, "32X"),
    "saturn" to PlatformLook(Color(0xFF4A4A52), 1.13f, "Saturn"),
    "dc" to PlatformLook(Color(0xFFE07A2E), 1.0f, "Dreamcast"),
    "tg16" to PlatformLook(Color(0xFF4A4A52), 0.73f, "TurboGrafx-16"),
    "turbografx-cd" to PlatformLook(Color(0xFF4A4A52), 1.13f, "TurboGrafx-CD"),
    "pokemon-mini" to PlatformLook(Color(0xFFC9B23E), 0.9f, "Pokémon mini"),
    "xbox" to PlatformLook(Color(0xFF4C7A34), 0.71f, "Xbox"),
    "arcade" to PlatformLook(Color(0xFF9E3A30), 0.75f, "Arcade"),
  )
