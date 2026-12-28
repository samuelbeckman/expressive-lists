package com.expressivelists

import android.content.Context
import android.os.Build
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

internal fun listsColors(context: Context, colourName: String, dark: Boolean): ColorScheme {
    if (colourName == WALLPAPER_THEME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    return listsColors(accentFor(colourName), dark)
}

internal fun wallpaperSwatchColors(context: Context): Pair<Color, Color> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dynamic = dynamicLightColorScheme(context)
        dynamic.primary to lerp(dynamic.primary, dynamic.tertiary, 0.55f)
    } else {
        val fallback = accentFor("Sage")
        fallback to fallback
    }

internal fun listsColors(accent: Color, dark: Boolean): ColorScheme {
    val background = if (dark) Color(0xFF141719) else Color(0xFFFAFBFC)
    val surface = if (dark) Color(0xFF202528) else Color.White
    val primary = if (dark) lerp(accent, Color.White, .45f) else accent
    val container = lerp(surface, accent, if (dark) .32f else .13f)
    val onSurface = if (dark) Color(0xFFE8ECEE) else Color(0xFF20272B)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(primary = primary, onPrimary = if (dark) background else Color.White,
        primaryContainer = container, onPrimaryContainer = if (dark) lerp(accent, Color.White, .7f) else lerp(accent, Color.Black, .38f),
        secondary = primary, onSecondary = if (dark) background else Color.White,
        secondaryContainer = container, onSecondaryContainer = onSurface,
        tertiary = primary, tertiaryContainer = container, onTertiaryContainer = onSurface,
        background = background, onBackground = onSurface, surface = surface, onSurface = onSurface,
        surfaceVariant = lerp(surface, accent, .06f), onSurfaceVariant = if (dark) Color(0xFFB8C2C7) else Color(0xFF566269),
        surfaceContainerLowest = background, surfaceContainerLow = lerp(surface, accent, .035f),
        surfaceContainer = lerp(surface, accent, .06f), surfaceContainerHigh = lerp(surface, accent, .09f),
        surfaceContainerHighest = lerp(surface, accent, .12f), surfaceTint = primary,
        outline = lerp(onSurface, surface, .6f), outlineVariant = lerp(surface, accent, .18f))
}

internal fun accentFor(name: String): Color = when (name) {
    "Lavender" -> Color(0xFF786597)
    "Ocean" -> Color(0xFF087D92)
    "Peach" -> Color(0xFFA66A4F)
    "Coral" -> Color(0xFFB94740)
    "Rose" -> Color(0xFFA84970)
    "Amber" -> Color(0xFF936600)
    "Forest" -> Color(0xFF32683E)
    "Sky" -> Color(0xFF226FAD)
    "Indigo" -> Color(0xFF5057A5)
    "Plum" -> Color(0xFF85448E)
    "Slate" -> Color(0xFF556570)
    else -> Color(0xFF47766A)
}
