package com.nixpix.visage.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nixpix.visage.model.WeatherKind
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    borderColor: Color = VisageColors.GlassBorder,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xF01A2338), Color(0xEB0B1120))))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x0DFFFFFF))), shape),
        content = content
    )
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 21.dp,
    tint: Color = VisageColors.TextPrimary,
    container: Color = Color(0xFF141B2C)
) {
    Box(
        modifier = modifier
            .size(size)
            .shadow(10.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(CircleShape)
            .background(container.copy(alpha = 0.94f))
            .border(1.dp, Color(0x33FFFFFF), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    accent: Color = VisageColors.Blue
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (filled) accent else Color(0xFF18213A),
        contentColor = if (filled) Color.White else VisageColors.TextPrimary,
        border = BorderStroke(1.dp, if (filled) Color.Transparent else VisageColors.GlassBorder)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = VisageColors.TextDim
    )
}

@Composable
fun ListeningBars(
    modifier: Modifier = Modifier,
    color: Color = VisageColors.BlueLight,
    barCount: Int = 5
) {
    val transition = rememberInfiniteTransition(label = "bars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gap = w / (barCount * 2f - 1f)
        for (i in 0 until barCount) {
            val a = 0.3f + 0.7f * ((sin(phase + i * 1.25f) + 1f) / 2f)
            val bh = h * a
            val x = i * gap * 2f + gap / 2f
            drawLine(
                color = color,
                start = Offset(x, (h - bh) / 2f),
                end = Offset(x, (h + bh) / 2f),
                strokeWidth = gap,
                cap = StrokeCap.Round
            )
        }
    }
}

// ---------------------------------------------------------------------------------------
// Custom Canvas weather glyphs (no emoji dependency, crisp at any size)
// ---------------------------------------------------------------------------------------

@Composable
fun WeatherGlyph(kind: WeatherKind, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) { drawWeatherGlyph(kind, size.minDimension) }
}

fun DrawScope.drawWeatherGlyph(kind: WeatherKind, side: Float) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = side * 0.5f
    val sunColor = Color(0xFFFFD166)
    val cloudColor = Color(0xFFC7D8FF)
    val rainColor = Color(0xFF6FA0FF)
    val snowColor = Color(0xFFE8F2FF)
    when (kind) {
        WeatherKind.CLEAR -> drawSun(Offset(cx, cy), r * 0.34f)
        WeatherKind.PARTLY -> {
            drawSun(Offset(cx + r * 0.30f, cy - r * 0.30f), r * 0.22f)
            drawCloud(Offset(cx - r * 0.10f, cy + r * 0.12f), r * 1.0f, cloudColor)
        }
        WeatherKind.CLOUDY -> {
            drawCloud(Offset(cx - r * 0.22f, cy - r * 0.18f), r * 0.82f, cloudColor.copy(alpha = 0.55f))
            drawCloud(Offset(cx + r * 0.06f, cy + r * 0.10f), r * 1.06f, cloudColor)
        }
        WeatherKind.FOG -> {
            drawCloud(Offset(cx, cy - r * 0.22f), r * 0.98f, cloudColor.copy(alpha = 0.9f))
            for (i in 0 until 3) {
                val y = cy + r * (0.24f + i * 0.16f)
                val inset = r * (0.10f + i * 0.06f)
                drawLine(cloudColor.copy(alpha = 0.8f), Offset(cx - r * 0.46f + inset, y), Offset(cx + r * 0.46f - inset, y), strokeWidth = side * 0.055f, cap = StrokeCap.Round)
            }
        }
        WeatherKind.DRIZZLE, WeatherKind.RAIN -> {
            drawCloud(Offset(cx, cy - r * 0.18f), r * 1.06f, cloudColor)
            val dropCount = if (kind == WeatherKind.RAIN) 3 else 3
            for (i in 0 until dropCount) {
                val x = cx + (i - 1) * r * 0.32f
                val top = cy + r * 0.24f + if (i == 1) r * 0.08f else 0f
                val len = if (kind == WeatherKind.RAIN) r * 0.34f else r * 0.2f
                drawLine(rainColor, Offset(x + r * 0.05f, top), Offset(x - r * 0.03f, top + len), strokeWidth = side * (if (kind == WeatherKind.RAIN) 0.075f else 0.05f), cap = StrokeCap.Round)
            }
        }
        WeatherKind.SNOW -> {
            drawCloud(Offset(cx, cy - r * 0.20f), r * 1.02f, cloudColor)
            for (i in 0 until 3) {
                val c = Offset(cx + (i - 1) * r * 0.32f, cy + r * 0.32f + if (i == 1) r * 0.08f else 0f)
                drawFlake(c, r * 0.10f, snowColor, side * 0.045f)
            }
        }
        WeatherKind.STORM -> {
            drawCloud(Offset(cx, cy - r * 0.22f), r * 1.06f, cloudColor)
            val bolt = Path().apply {
                moveTo(cx + r * 0.06f, cy + r * 0.12f)
                lineTo(cx - r * 0.16f, cy + r * 0.42f)
                lineTo(cx + r * 0.02f, cy + r * 0.42f)
                lineTo(cx - r * 0.10f, cy + r * 0.72f)
                lineTo(cx + r * 0.24f, cy + r * 0.34f)
                lineTo(cx + r * 0.06f, cy + r * 0.34f)
                lineTo(cx + r * 0.22f, cy + r * 0.12f)
                close()
            }
            drawPath(bolt, color = sunColor)
        }
    }
}

private fun DrawScope.drawSun(center: Offset, radius: Float, alpha: Float = 1f) {
    drawCircle(color = Color(0xFFFFD166).copy(alpha = alpha), radius = radius, center = center)
    drawCircle(color = Color(0xFFFFE7A8).copy(alpha = alpha * 0.55f), radius = radius * 0.58f, center = center)
    val rays = 8
    for (i in 0 until rays) {
        val a = i * Math.PI / 4.0
        val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(
            color = Color(0xFFFFD166).copy(alpha = alpha),
            start = center + dir * (radius * 1.38f),
            end = center + dir * (radius * 1.85f),
            strokeWidth = radius * 0.20f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawCloud(center: Offset, width: Float, color: Color) {
    val h = width * 0.55f
    val baseY = center.y + h * 0.16f
    drawCircle(color, width * 0.22f, Offset(center.x - width * 0.23f, baseY))
    drawCircle(color, width * 0.31f, Offset(center.x - width * 0.02f, baseY - h * 0.20f))
    drawCircle(color, width * 0.23f, Offset(center.x + width * 0.25f, baseY))
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - width * 0.42f, baseY - h * 0.02f),
        size = Size(width * 0.84f, h * 0.42f),
        cornerRadius = CornerRadius(h * 0.21f, h * 0.21f)
    )
}

private fun DrawScope.drawFlake(center: Offset, radius: Float, color: Color, stroke: Float) {
    for (i in 0 until 3) {
        val a = i * Math.PI / 3.0
        val dir = Offset(cos(a).toFloat(), sin(a).toFloat()) * radius
        drawLine(color, center - dir, center + dir, strokeWidth = stroke, cap = StrokeCap.Round)
    }
    drawCircle(color, radius * 0.28f, center)
}
