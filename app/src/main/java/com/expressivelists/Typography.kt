@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.expressivelists

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Bundled Google Sans Flex; optical sizes and weight instances shared with Expressive Clock.
private val INSTANTIATED_WEIGHTS = intArrayOf(400, 500, 600, 700)

private val familyCache = HashMap<Int, FontFamily>()

/**
 * A [FontFamily] of Google Sans Flex pinned to one optical size.
 *
 * `opsz` is clamped to the axis range published for the font (6–144); the merged binary we bundle
 * exposes `opsz` 6..144 and `wght` 1..1000 and nothing else, which is exactly the axis set the
 * documented type scale needs, since every style sets `wdth`, `GRAD`, `ROND`, `slnt`, `CRSV`,
 * `FILL` and `HEXP` to their defaults.
 */
private fun googleSansFlex(opticalSize: Float): FontFamily = familyCache.getOrPut(opticalSize.toInt()) {
    val opsz = opticalSize.coerceIn(6f, 144f)
    FontFamily(
        INSTANTIATED_WEIGHTS.map { w ->
            Font(
                resId = R.font.google_sans_flex,
                weight = FontWeight(w),
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(w),
                    FontVariation.Setting("opsz", opsz),
                ),
            )
        },
    )
}

/** Builds one style with its optical size locked to its point size, per the spec's tokens. */
private fun style(
    size: Int,
    lineHeight: Int,
    weight: Int,
    tracking: Double = 0.0,
): TextStyle = TextStyle(
    fontFamily = googleSansFlex(size.toFloat()),
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
)

private val REGULAR = 400
private val MEDIUM = 500
private val BOLD = 700

fun listsTypography(): Typography = Typography().copy(
    // Display / Headline / Title-Large, which are the spec's "Google Sans" roles.
    displayLarge = style(57, 64, REGULAR),
    displayMedium = style(45, 52, REGULAR),
    displaySmall = style(36, 44, REGULAR),
    headlineLarge = style(32, 40, REGULAR),
    headlineMedium = style(28, 36, REGULAR),
    headlineSmall = style(24, 32, REGULAR),
    titleLarge = style(22, 28, REGULAR),

    // Title-Medium and below: the spec's "Google Sans Text" roles, reproduced via opsz.
    titleMedium = style(16, 24, MEDIUM),
    titleSmall = style(14, 20, MEDIUM),
    bodyLarge = style(16, 24, REGULAR),
    bodyMedium = style(14, 20, REGULAR),
    bodySmall = style(12, 16, REGULAR, tracking = 0.1),
    labelLarge = style(14, 20, MEDIUM),
    labelMedium = style(12, 16, MEDIUM, tracking = 0.1),
    labelSmall = style(11, 16, MEDIUM, tracking = 0.1),

)
