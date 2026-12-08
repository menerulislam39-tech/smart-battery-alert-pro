package com.smartbattery.alert.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.smartbattery.alert.toBengaliDigits
import com.smartbattery.alert.ui.theme.ElectricGreen
import com.smartbattery.alert.ui.theme.GlowGreen
import com.smartbattery.alert.ui.theme.RingTrack
import com.smartbattery.alert.ui.theme.SoftGreen

/**
 * The design's big round battery ring: a gradient sweep arc with a
 * soft green glow, dark track, and the % in Bengali digits.
 * Drawn with Canvas — no new dependency.
 */
@Composable
fun BatteryRing(levelPercent: Int, modifier: Modifier = Modifier) {
    val fraction by animateFloatAsState(
        targetValue = (levelPercent.coerceIn(0, 100) / 100f),
        animationSpec = tween(durationMillis = 400),
        label = "batteryRing"
    )
    Box(modifier = modifier.size(240.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(240.dp)) {
            val gradient = Brush.sweepGradient(
                listOf(SoftGreen, ElectricGreen, GlowGreen, SoftGreen)
            )
            // Glow: same arc, wider and faint, behind everything.
            drawArc(
                brush = gradient,
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                style = Stroke(width = 44f, cap = StrokeCap.Round),
                alpha = 0.18f
            )
            // Dark track.
            drawArc(
                color = RingTrack,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = 18f, cap = StrokeCap.Round)
            )
            // Gradient arc.
            drawArc(
                brush = gradient,
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                style = Stroke(width = 18f, cap = StrokeCap.Round)
            )
        }
        Text(
            text = if (levelPercent >= 0) "${toBengaliDigits(levelPercent)}%" else "—",
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}
