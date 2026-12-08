package com.smartbattery.alert.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartbattery.alert.ui.theme.BackgroundDark
import com.smartbattery.alert.ui.theme.CardDark
import com.smartbattery.alert.ui.theme.ElectricGreen
import com.smartbattery.alert.ui.theme.TextSecondary

/**
 * Shared pieces of the user's UI design (dark black-green, bright
 * green accent, glow borders, big green pill buttons) — so every
 * screen speaks the same visual language without a new dependency.
 * All glyphs are drawn with Canvas: the project has no icon pack.
 */

/** Bright green pill button — the design's "Allow Now" / "Test Alert". */
@Composable
fun GreenButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    fontSize: Int = 18,
    height: Dp = 56.dp
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (danger) Color(0xFFFF5252) else ElectricGreen,
            contentColor = if (danger) Color.White else Color.Black,
            disabledContainerColor = ElectricGreen.copy(alpha = 0.35f),
            disabledContentColor = Color.Black.copy(alpha = 0.5f)
        ),
        shape = RoundedCornerShape(28.dp)
    ) {
        Text(text, fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
    }
}

/** Green-outlined pill button — the design's secondary actions. */
@Composable
fun GreenOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fontSize: Int = 18
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.5.dp, ElectricGreen),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricGreen)
    ) {
        Text(text, fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
    }
}

/** Dark-green card with a soft green glow border — the design's cards. */
@Composable
fun GlowCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

/** Green shield with a check — the design's permission-screen mark. */
@Composable
fun ShieldCheckIcon(modifier: Modifier = Modifier, size: Dp = 96.dp) {
    Canvas(modifier = modifier.size(size)) {
        // NOTE: the composable's `size` param is a Dp, so it shadows
        // DrawScope.size here — convert it to px instead of using
        // .width/.height (those exist on DrawScope's Size, not on Dp).
        val w = size.toPx()
        val h = size.toPx()
        val shield = Path().apply {
            moveTo(w * 0.5f, h * 0.02f)
            lineTo(w * 0.96f, h * 0.16f)
            lineTo(w * 0.96f, h * 0.52f)
            cubicTo(w * 0.96f, h * 0.78f, w * 0.74f, h * 0.94f, w * 0.5f, h * 0.98f)
            cubicTo(w * 0.26f, h * 0.94f, w * 0.04f, h * 0.78f, w * 0.04f, h * 0.52f)
            lineTo(w * 0.04f, h * 0.16f)
            close()
        }
        // Glow first (wide, faint), then the crisp outline.
        drawPath(shield, color = ElectricGreen.copy(alpha = 0.25f), style = Stroke(width = 16f))
        drawPath(shield, color = CardDark, style = Fill)
        drawPath(shield, color = ElectricGreen, style = Stroke(width = 5f))
        val check = Path().apply {
            moveTo(w * 0.28f, h * 0.52f)
            lineTo(w * 0.44f, h * 0.68f)
            lineTo(w * 0.74f, h * 0.34f)
        }
        drawPath(
            check,
            color = ElectricGreen,
            style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/** Small lightning bolt in a green rounded square (design's history rows). */
@Composable
fun BoltIcon(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(48.dp)
            .background(ElectricGreen, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(28.dp)) {
            val w = size.width
            val h = size.height
            val bolt = Path().apply {
                moveTo(w * 0.58f, h * 0.02f)
                lineTo(w * 0.22f, h * 0.56f)
                lineTo(w * 0.46f, h * 0.56f)
                lineTo(w * 0.38f, h * 0.98f)
                lineTo(w * 0.78f, h * 0.42f)
                lineTo(w * 0.52f, h * 0.42f)
                close()
            }
            drawPath(bolt, color = Color.Black)
        }
    }
}

/** Bottom-nav tab kinds (Home / History / Guide / Settings). The
 * design's 4th tab is Analytics — the app has no analytics screen,
 * so Guide takes its place. */
enum class NavKind { HOME, HISTORY, GUIDE, SETTINGS }

/** Canvas-drawn tab glyph — the project has no icon pack. */
@Composable
fun NavGlyph(kind: NavKind, active: Boolean, modifier: Modifier = Modifier) {
    val color = if (active) ElectricGreen else TextSecondary
    Canvas(modifier = modifier.size(24.dp)) {
        when (kind) {
            NavKind.HOME -> {
                val roof = Path().apply {
                    moveTo(size.width * 0.5f, size.height * 0.08f)
                    lineTo(size.width * 0.95f, size.height * 0.48f)
                    lineTo(size.width * 0.78f, size.height * 0.48f)
                    lineTo(size.width * 0.78f, size.height * 0.92f)
                    lineTo(size.width * 0.22f, size.height * 0.92f)
                    lineTo(size.width * 0.22f, size.height * 0.48f)
                    lineTo(size.width * 0.05f, size.height * 0.48f)
                    close()
                }
                drawPath(roof, color = color)
            }
            NavKind.HISTORY -> {
                drawArc(
                    color = color,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = 4f)
                )
                drawLine(
                    color,
                    start = center,
                    end = Offset(center.x, center.y - size.height * 0.26f),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color,
                    start = center,
                    end = Offset(center.x + size.width * 0.2f, center.y),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round
                )
            }
            NavKind.GUIDE -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(size.width * 0.15f, size.height * 0.1f),
                    size = Size(size.width * 0.7f, size.height * 0.8f),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 4f)
                )
                drawLine(
                    color,
                    start = Offset(size.width * 0.5f, size.height * 0.12f),
                    end = Offset(size.width * 0.5f, size.height * 0.88f),
                    strokeWidth = 4f
                )
            }
            NavKind.SETTINGS -> {
                // Sliders: three lines, each with a knob.
                listOf(0.25f, 0.5f, 0.75f).forEachIndexed { i, y ->
                    val dotX = size.width * (0.3f + 0.2f * i)
                    drawLine(
                        color,
                        start = Offset(size.width * 0.1f, size.height * y),
                        end = Offset(size.width * 0.9f, size.height * y),
                        strokeWidth = 4f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = BackgroundDark, radius = 7f, center = Offset(dotX, size.height * y))
                    drawCircle(
                        color = color,
                        radius = 7f,
                        center = Offset(dotX, size.height * y),
                        style = Stroke(width = 4f)
                    )
                }
            }
        }
    }
}
