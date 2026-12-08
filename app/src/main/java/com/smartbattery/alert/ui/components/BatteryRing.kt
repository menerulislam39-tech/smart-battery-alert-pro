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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.smartbattery.alert.ui.theme.AccentBlue
import com.smartbattery.alert.ui.theme.ElectricGreen

/** Animated battery ring: the sweep animates smoothly when the level changes. */
@Composable
fun BatteryRing(levelPercent: Int, modifier: Modifier = Modifier) {
    val fraction by animateFloatAsState(
        targetValue = (levelPercent.coerceIn(0, 100) / 100f),
        animationSpec = tween(durationMillis = 600),
        label = "battery-ring"
    )
    Box(modifier = modifier.size(220.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(220.dp)) {
            drawArc(
                color = AccentBlue.copy(alpha = 0.25f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = 18f, cap = StrokeCap.Round)
            )
            drawArc(
                color = ElectricGreen,
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                style = Stroke(width = 18f, cap = StrokeCap.Round)
            )
        }
        Text(
            text = if (levelPercent >= 0) "$levelPercent%" else "—",
            style = MaterialTheme.typography.displayLarge
        )
    }
}
