package com.barnabas.absorb.wear.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.wear.compose.material.Colors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The phone app's theme colour, as it last sent it in its player state:
 * the colour the user picked, or the one it took from the playing book's
 * cover. The watch dresses in it so both apps look like one. Kept across
 * restarts so the watch does not flash teal before the phone speaks.
 */
object PhoneTheme {
    private const val PREFS = "absorb_wear_playback"
    private const val KEY_COLOR = "phone_theme_color"
    private const val KEY_TONAL = "phone_tonal"
    private const val KEY_TONAL_STRENGTH = "phone_tonal_strength"
    private const val KEY_TONAL_SOFT = "phone_tonal_soft"
    private const val STRENGTH_DEFAULT = 0.5f

    /** The phone's Tonal style while it is on: every surface a shade of
     *  the colour instead of black and gray. */
    data class Tonal(val strength: Float, val soft: Boolean)

    private var prefs: SharedPreferences? = null
    private val _color = MutableStateFlow<Color?>(null)
    val color: StateFlow<Color?> = _color.asStateFlow()
    private val _tonal = MutableStateFlow<Tonal?>(null)
    val tonal: StateFlow<Tonal?> = _tonal.asStateFlow()

    fun init(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        val stored = p.getLong(KEY_COLOR, 0L)
        if (stored != 0L) _color.value = Color(stored.toInt())
        if (p.getBoolean(KEY_TONAL, false)) {
            _tonal.value = Tonal(p.getFloat(KEY_TONAL_STRENGTH, STRENGTH_DEFAULT), p.getBoolean(KEY_TONAL_SOFT, false))
        }
    }

    /** The phone's Tonal style as it last sent it. */
    fun adoptTonal(on: Boolean, strength: Double, soft: Boolean) {
        val next = if (on) Tonal(strength.toFloat().coerceIn(0f, 1f), soft) else null
        if (_tonal.value == next) return
        _tonal.value = next
        prefs?.edit()
            ?.putBoolean(KEY_TONAL, on)
            ?.putFloat(KEY_TONAL_STRENGTH, next?.strength ?: STRENGTH_DEFAULT)
            ?.putBoolean(KEY_TONAL_SOFT, soft)
            ?.apply()
    }

    /**
     * A dark shade of [seed] at [lightness], the way the phone's Tonal
     * style makes its surfaces: the colour kept under [maxSaturation] and
     * thinned or strengthened by the strength setting. Yellow, green and
     * cyan are far brighter to the eye than red or blue at the same
     * lightness, so a shade of them is brought down until it is not much
     * brighter than the gray it stands in for.
     */
    fun shade(seed: Color, lightness: Float, maxSaturation: Float, tonal: Tonal): Color {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(seed.toArgb(), hsl)
        val a = tonal.strength.coerceIn(0f, 1f)
        val thin = if (a >= STRENGTH_DEFAULT) 1f else 0.15f + 0.85f * a / STRENGTH_DEFAULT
        val extra = if (a <= STRENGTH_DEFAULT) 0f else (a - STRENGTH_DEFAULT) / (1f - STRENGTH_DEFAULT)
        val seedSaturation = minOf(1f, hsl[1] * (if (tonal.soft) 0.7f else 1f) * (1f + 0.6f * extra))
        val limit = maxSaturation + (1f - maxSaturation) * extra
        val saturation = minOf(seedSaturation, limit) * thin
        val ceiling = 1.5f * Color(lightness, lightness, lightness).luminance()
        var l = lightness
        var c = Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], saturation, l)))
        while (c.luminance() > ceiling && l > 0.02f) {
            l -= 0.005f
            c = Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], saturation, l)))
        }
        return c
    }

    /** The page behind everything, deeper than the phone's: a watch face
     *  is small and every lit pixel costs battery. */
    fun page(seed: Color, tonal: Tonal): Color = shade(seed, 0.06f, 0.6f, tonal)

    /** Rows, chips and cards, a step off the page. */
    fun row(seed: Color, tonal: Tonal): Color = shade(seed, 0.15f, 0.6f, tonal)

    /** [argb] as the phone sends it; zero means it sent none. */
    fun adopt(argb: Long) {
        if (argb == 0L) return
        val c = Color(argb.toInt())
        if (_color.value == c) return
        _color.value = c
        prefs?.edit()?.putLong(KEY_COLOR, argb)?.apply()
    }

    /** The watch's palette built on the phone's colour: lifted enough to
     *  read on black, with a lighter companion for the secondary. Under
     *  [tonal] the page and its rows are shades of the colour too. */
    fun colors(seed: Color, base: Colors, tonal: Tonal? = null): Colors {
        val primary = readable(seed)
        return base.copy(
            primary = primary,
            primaryVariant = darken(primary, 0.15f),
            secondary = lighten(primary, 0.35f),
            background = tonal?.let { page(seed, it) } ?: base.background,
            surface = tonal?.let { row(seed, it) } ?: base.surface,
            onPrimary = if (primary.luminance() > 0.45f) Color.Black else Color.White,
            onSecondary = Color.Black,
        )
    }

    private fun readable(color: Color): Color {
        val lum = color.luminance()
        return when {
            lum < 0.08f -> lighten(color, 0.55f)
            lum < 0.18f -> lighten(color, 0.3f)
            else -> color
        }
    }

    private fun lighten(c: Color, amount: Float): Color =
        Color(
            red = c.red + (1f - c.red) * amount,
            green = c.green + (1f - c.green) * amount,
            blue = c.blue + (1f - c.blue) * amount,
            alpha = c.alpha,
        )

    private fun darken(c: Color, amount: Float): Color =
        Color(red = c.red * (1f - amount), green = c.green * (1f - amount), blue = c.blue * (1f - amount), alpha = c.alpha)
}
