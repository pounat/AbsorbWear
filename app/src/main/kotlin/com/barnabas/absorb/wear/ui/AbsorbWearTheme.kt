package com.barnabas.absorb.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Typography

// Primary sampled from app_icon_foreground.png's central waveform bar;
// secondary is a lighter teal taken from the icon's outer bars. These are
// the watch's own colours until the phone has sent its theme colour.
private val AbsorbTealPrimary = Color(0xFF62B0AC)
private val AbsorbTealVariant = Color(0xFF4F9D99)
private val AbsorbTealSecondary = Color(0xFF95CECC)

private val AbsorbWearColors = Colors(
    primary = AbsorbTealPrimary,
    primaryVariant = AbsorbTealVariant,
    secondary = AbsorbTealSecondary,
    background = Color.Black,
    surface = Color(0xFF1A1A1A),
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = Color.White,
    onSurface = Color.White,
)

// The smallest style is 10sp by default; everything set in it here is worth
// reading, and Google Play asks for 12sp on that.
private val AbsorbWearTypography = Typography().let { it.copy(caption3 = it.caption3.copy(fontSize = 12.sp, lineHeight = 14.sp)) }

@Composable
fun AbsorbWearTheme(content: @Composable () -> Unit) {
    val phone by PhoneTheme.color.collectAsState()
    val tonal by PhoneTheme.tonal.collectAsState()
    val colors = remember(phone, tonal) { phone?.let { PhoneTheme.colors(it, AbsorbWearColors, tonal) } ?: AbsorbWearColors }
    MaterialTheme(colors = colors, typography = AbsorbWearTypography, content = content)
}

/** The page colour for what sits outside the theme: black, or under the
 *  phone's Tonal style a deep shade of its colour. */
@Composable
fun absorbPageColor(): Color {
    val phone by PhoneTheme.color.collectAsState()
    val tonal by PhoneTheme.tonal.collectAsState()
    return remember(phone, tonal) {
        val seed = phone
        val t = tonal
        if (seed != null && t != null) PhoneTheme.page(seed, t) else Color.Black
    }
}

/** What dims a player's blurred cover so its text reads: black, or under
 *  Tonal a shade of that book's own colour [accent]. */
@Composable
fun playerScrim(accent: Color): Color {
    val tonal by PhoneTheme.tonal.collectAsState()
    return remember(accent, tonal) {
        tonal?.let { PhoneTheme.shade(accent, 0.10f, 0.6f, it).copy(alpha = 0.72f) } ?: Color.Black.copy(alpha = 0.66f)
    }
}
