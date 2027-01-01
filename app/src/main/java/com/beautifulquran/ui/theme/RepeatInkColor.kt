package com.beautifulquran.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces

/**
 * The repeat wash's colour after the Ink Lab's saturation and brightness
 * dials. Both 1 leave [base] untouched; saturation scales Oklab chroma and
 * brightness scales Oklab lightness, so the theme's hue holds at any setting.
 */
internal fun repeatInkColor(base: Color, saturation: Float, brightness: Float): Color {
    if (saturation == 1f && brightness == 1f) return base
    val lab = base.convert(ColorSpaces.Oklab)
    return Color(
        red = (lab.red * brightness).coerceIn(0f, 1f),
        green = lab.green * saturation,
        blue = lab.blue * saturation,
        alpha = base.alpha,
        colorSpace = ColorSpaces.Oklab,
    ).convert(ColorSpaces.Srgb)
}
