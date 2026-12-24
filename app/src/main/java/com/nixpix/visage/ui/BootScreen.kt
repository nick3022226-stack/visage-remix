package com.nixpix.visage.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nixpix.visage.model.BootPhase
import com.nixpix.visage.model.UiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun BootScreen(state: UiState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "boot")
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )

    Box(modifier.fillMaxSize().background(VisageColors.Ink), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height * 0.42f)
            val r = maxOf(size.width, size.height) * 0.75f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VisageColors.Blue.copy(alpha = 0.14f + 0.06f * pulse), Color.Transparent),
                    center = c, radius = r
                ),
                radius = r, center = c
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 30.dp)
        ) {
            Canvas(Modifier.size(148.dp)) {
                val w = size.width
                val h = size.height
                val c = Offset(w / 2f, h / 2f)
                // Soft halo and ring
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(VisageColors.Blue.copy(alpha = 0.20f), Color.Transparent),
                        center = c, radius = w * 0.55f
                    ),
                    radius = w * 0.55f, center = c
                )
                drawCircle(
                    color = VisageColors.Blue.copy(alpha = 0.35f),
                    radius = w * 0.42f, center = c,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.012f)
                )
                // Mini Visage face
                val eyeR = w * 0.105f * (1f + 0.04f * pulse)
                val eyeY = h * 0.40f
                val blinkSquash = 1f - 0.85f * (if (pulse > 0.86f) (pulse - 0.86f) / 0.14f else 0f)
                drawOval(
                    color = VisageColors.Blue,
                    topLeft = Offset(w * 0.30f - eyeR, eyeY - eyeR * blinkSquash),
                    size = androidx.compose.ui.geometry.Size(eyeR * 2f, eyeR * 2f * blinkSquash)
                )
                drawOval(
                    color = VisageColors.Blue,
                    topLeft = Offset(w * 0.70f - eyeR, eyeY - eyeR * blinkSquash),
                    size = androidx.compose.ui.geometry.Size(eyeR * 2f, eyeR * 2f * blinkSquash)
                )
                val mw = w * 0.30f
                val mh = h * 0.16f
                val mx = w * 0.5f
                val my = h * 0.60f
                val path = Path().apply {
                    moveTo(mx - mw / 2f, my)
                    lineTo(mx + mw / 2f, my)
                    lineTo(mx + mw / 2f, my + mh * 0.42f)
                    cubicTo(mx + mw / 2f, my + mh * 0.82f, mx + mw * 0.26f, my + mh, mx, my + mh)
                    cubicTo(mx - mw * 0.26f, my + mh, mx - mw / 2f, my + mh * 0.82f, mx - mw / 2f, my + mh * 0.42f)
                    close()
                }
                drawPath(path, VisageColors.Blue)
                // Orbiting spark
                val a = Math.toRadians(spin.toDouble()).toFloat()
                val orbit = Offset(c.x + cos(a) * w * 0.42f, c.y + sin(a) * w * 0.42f)
                drawCircle(VisageColors.BlueLight.copy(alpha = 0.35f), w * 0.045f, orbit)
                drawCircle(VisageColors.BlueLight, w * 0.022f, orbit)
            }

            Spacer(Modifier.height(22.dp))
            Text(
                "VISAGE",
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 34.sp, letterSpacing = 10.sp),
                color = VisageColors.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "LOCAL · PRIVATE · YOURS",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 3.2.sp, fontSize = 9.sp),
                color = VisageColors.BlueLight
            )
            Spacer(Modifier.height(34.dp))

            if (state.bootPhase == BootPhase.ERROR) {
                Text("I couldn't wake up", style = MaterialTheme.typography.titleMedium, color = VisageColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text(
                    state.bootError ?: "Something went wrong while loading the local models.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VisageColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                PillButton("Retry", onRetry, filled = true, accent = VisageColors.Blue)
            } else {
                val copying = state.bootPhase == BootPhase.COPYING
                val progress = state.bootProgress.coerceIn(0f, 1f)
                Text(
                    state.bootMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VisageColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .width(236.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF18223A))
                ) {
                    if (copying) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .clip(RoundedCornerShape(50))
                                .background(Brush.horizontalGradient(listOf(VisageColors.BlueDeep, VisageColors.Blue, VisageColors.BlueLight)))
                        )
                    } else {
                        val frac = spin / 360f
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(0.36f)
                                .offset(x = 84.dp * frac)
                                .clip(RoundedCornerShape(50))
                                .background(Brush.horizontalGradient(listOf(VisageColors.Blue, VisageColors.BlueLight, VisageColors.Blue)))
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (copying) {
                    Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = VisageColors.BlueLight)
                    Spacer(Modifier.height(6.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!copying) {
                        CircularProgressIndicator(
                            color = VisageColors.BlueLight,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (copying) "Unpacking once · then everything runs offline" else "Loading the local model · no internet needed",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextDim,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "First launch copies the bundled models to private storage.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = VisageColors.TextDim,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
