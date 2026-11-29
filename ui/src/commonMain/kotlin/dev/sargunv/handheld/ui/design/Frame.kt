package dev.sargunv.handheld.ui.design

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** Behind the screens of the development frame, which shows both screens in one window. */
fun Modifier.frameBackground(): Modifier = background(Color(0xFF111111))

/** A screen of the development frame, black like a screen that's off. */
fun Modifier.frameScreen(): Modifier = background(Color.Black)
