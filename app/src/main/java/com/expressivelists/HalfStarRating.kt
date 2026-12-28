package com.expressivelists

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.round

@Composable
internal fun HalfStarRating(value: Double, onChange: (Double) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (value == 0.0) "Your rating · Not rated" else "Your rating · ${ratingLabel(value)} / 5", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton({ onChange(0.0) }, enabled = value > 0) { Text("Clear rating") }
        }
        FlowRow(Modifier.clearAndSetSemantics {
            contentDescription = "Your rating"
            stateDescription = if (value == 0.0) "Not rated" else "${ratingLabel(value)} out of 5 stars"
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..5f, 9)
            setProgress { requested -> onChange((round(requested * 2) / 2).toDouble().coerceIn(0.0, 5.0)); true }
            customActions = listOf(
                CustomAccessibilityAction("Increase rating by half a star") { onChange((value + .5).coerceAtMost(5.0)); true },
                CustomAccessibilityAction("Decrease rating by half a star") { onChange((value - .5).coerceAtLeast(0.0)); true },
                CustomAccessibilityAction("Reset to Not rated") { onChange(0.0); true },
            )
        }) {
            (1..5).forEach { star ->
                Box(Modifier.size(48.dp).pointerInput(star, onChange) {
                    detectTapGestures { point -> onChange(if (point.x < size.width / 2f) star - .5 else star.toDouble()) }
                }, contentAlignment = Alignment.Center) {
                    Icon(when { value >= star -> Icons.Outlined.Star; value >= star - .5 -> Icons.Outlined.StarHalf; else -> Icons.Outlined.StarBorder }, null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                }
            }
        }
    }
}
