package com.phonepulse.monitor.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonepulse.monitor.data.speedtest.SpeedTestEngine
import com.phonepulse.monitor.data.speedtest.SpeedUnit
import com.phonepulse.monitor.ui.theme.FluidMotion
import com.phonepulse.monitor.ui.theme.LocalAppearance
import com.phonepulse.monitor.ui.theme.MotionSpeed
import com.phonepulse.monitor.ui.theme.TabularNumberStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Authentic Nothing-style 5x7 LED dot-matrix typography & hardware Glyph graphics.
 */
@Composable
fun DotMatrixText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onBackground,
    dimDotColor: Color = Color.Transparent,
    dotSize: Dp = 2.6.dp,
    dotGap: Dp = 1.2.dp,
    charGapDots: Int = 1
) {
    val upper = text.uppercase()
    val glyphs = remember(upper) { upper.map { glyph5x7(it) } }
    val colsPerChar = 5
    val rows = 7
    val totalCols = if (glyphs.isEmpty()) 1 else glyphs.size * colsPerChar + (glyphs.size - 1) * charGapDots

    val stepPxDp = dotSize + dotGap
    val widthDp = stepPxDp * totalCols
    val heightDp = stepPxDp * rows

    Canvas(modifier = modifier.size(width = widthDp, height = heightDp)) {
        val step = (dotSize + dotGap).toPx()
        val radius = dotSize.toPx() * 0.46f

        glyphs.forEachIndexed { charIndex, pattern ->
            val startCol = charIndex * (colsPerChar + charGapDots)
            for (r in 0 until rows) {
                val rowBits = pattern[r]
                for (c in 0 until colsPerChar) {
                    val lit = ((rowBits ushr (colsPerChar - 1 - c)) and 1) == 1
                    if (!lit && dimDotColor == Color.Transparent) continue
                    val cx = (startCol + c + 0.5f) * step
                    val cy = (r + 0.5f) * step
                    drawCircle(
                        color = if (lit) color else dimDotColor,
                        radius = radius,
                        center = Offset(cx, cy)
                    )
                }
            }
        }
    }
}

/**
 * Clean Nothing OS horizontal LED dot bar (replaces cluttered solid bars).
 */
@Composable
fun NothingDotBar(
    ratio: Float,
    activeColor: Color,
    modifier: Modifier = Modifier,
    dotCount: Int = 22
) {
    val animatedRatio by animateFloatAsState(
        targetValue = ratio.coerceIn(0f, 1f),
        animationSpec = FluidMotion.gentleSpring(),
        label = "dot_bar"
    )
    val trackDot = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
    ) {
        val activeCount = (animatedRatio * dotCount).roundToInt().coerceIn(0, dotCount)
        val step = size.width / dotCount.coerceAtLeast(1)
        val radius = (minOf(step * 0.32f, size.height * 0.34f)).coerceAtLeast(1.8.dp.toPx())
        val cy = size.height * 0.5f

        for (i in 0 until dotCount) {
            val cx = (i + 0.5f) * step
            drawCircle(
                color = if (i < activeCount) activeColor else trackDot,
                radius = radius,
                center = Offset(cx, cy)
            )
        }
    }
}

/**
 * Nothing Glyph & Dot-Matrix Pulse Ring emblem.
 */
@Composable
fun NothingGlyphRing(
    loadRatio: Float,
    isActive: Boolean,
    isBurstRunning: Boolean,
    modifier: Modifier = Modifier,
    onTap: (() -> Unit)? = null
) {
    val appearance = LocalAppearance.current
    val shouldAnimate = isActive && appearance.motionSpeed != MotionSpeed.REDUCED
    val accent = MaterialTheme.colorScheme.primary
    val subtleRing = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f)
    val brightRing = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)

    val phase: Float
    val pulse: Float
    if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "glyph_ring")
        val animPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (isBurstRunning) 1400 else 5600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "glyph_rot"
        )
        val animPulse by transition.animateFloat(
            initialValue = 0.72f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (isBurstRunning) 550 else 1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glyph_pulse"
        )
        phase = animPhase
        pulse = animPulse
    } else {
        phase = 0f
        pulse = 1f
    }

    val animLoad by animateFloatAsState(
        targetValue = loadRatio.coerceIn(0.08f, 1f),
        animationSpec = FluidMotion.gentleSpring(),
        label = "glyph_load"
    )

    Canvas(
        modifier = modifier
            .size(72.dp)
            .let { base ->
                if (onTap != null) {
                    base.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTap
                    )
                } else base
            }
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerR = size.minDimension * 0.44f
        val dotCount = 24
        val activeDots = (dotCount * animLoad).roundToInt().coerceIn(2, dotCount)

        // Outer Nothing dot-matrix ring
        for (i in 0 until dotCount) {
            val angleDeg = -90f + i * (360f / dotCount)
            val rad = angleDeg * (PI / 180.0)
            val x = cx + (outerR * cos(rad)).toFloat()
            val y = cy + (outerR * sin(rad)).toFloat()
            val isLit = i < activeDots
            drawCircle(
                color = if (isLit) brightRing else subtleRing,
                radius = if (isLit) 2.1.dp.toPx() else 1.5.dp.toPx(),
                center = Offset(x, y)
            )
        }

        // Inner broken Glyph arc
        val innerR = size.minDimension * 0.28f
        drawArc(
            color = accent.copy(alpha = 0.85f * pulse),
            startAngle = phase,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(cx - innerR, cy - innerR),
            size = Size(innerR * 2f, innerR * 2f),
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )
        drawArc(
            color = brightRing.copy(alpha = 0.45f),
            startAngle = phase + 180f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(cx - innerR, cy - innerR),
            size = Size(innerR * 2f, innerR * 2f),
            style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
        )

        // Signature Nothing status dot in center
        drawCircle(
            color = accent.copy(alpha = 0.22f * pulse),
            radius = 9.dp.toPx(),
            center = Offset(cx, cy)
        )
        drawCircle(
            color = accent,
            radius = 4.2.dp.toPx(),
            center = Offset(cx, cy)
        )
    }
}

/**
 * Nothing-style Dot-Matrix Arc Speedometer gauge.
 */
@Composable
fun NothingDotArcGauge(
    speedMbps: Float,
    unit: SpeedUnit,
    accentColor: Color,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val animatedMbps by animateFloatAsState(
        targetValue = speedMbps.coerceAtLeast(0f),
        animationSpec = tween(durationMillis = 220),
        label = "nothing_speed"
    )
    val ratio = (animatedMbps / 250f).coerceIn(0f, 1f)
    val converted = SpeedTestEngine.convertSpeedValue(animatedMbps, unit)
    val formattedValue = if (unit == SpeedUnit.KBPS || converted >= 100f) {
        "${converted.toInt()}"
    } else {
        String.format(java.util.Locale.US, "%.1f", converted)
    }
    val trackDot = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val activeDot = accentColor

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(210.dp)) {
            val strokePad = 18.dp.toPx()
            val radius = (size.minDimension - strokePad * 2f) / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f + 10.dp.toPx()
            val totalDots = 40
            val litDots = (totalDots * ratio).roundToInt().coerceIn(0, totalDots)

            for (i in 0 until totalDots) {
                val frac = i.toFloat() / (totalDots - 1)
                val angleDeg = 140f + frac * 260f
                val rad = angleDeg * (PI / 180.0)
                val x = cx + (radius * cos(rad)).toFloat()
                val y = cy + (radius * sin(rad)).toFloat()
                val lit = i < litDots
                val dotRadius = if (lit) 3.1.dp.toPx() else 2.0.dp.toPx()
                drawCircle(
                    color = if (lit) activeDot else trackDot,
                    radius = dotRadius,
                    center = Offset(x, y)
                )

                // Subtle outer tick marks every 5 dots
                if (i % 5 == 0) {
                    val outerR = radius + 8.dp.toPx()
                    val ox = cx + (outerR * cos(rad)).toFloat()
                    val oy = cy + (outerR * sin(rad)).toFloat()
                    drawCircle(
                        color = if (lit) activeDot.copy(alpha = 0.7f) else trackDot.copy(alpha = 0.45f),
                        radius = 1.2.dp.toPx(),
                        center = Offset(ox, oy)
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = formattedValue,
                style = TabularNumberStyle.copy(
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1).sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = unit.label.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.8.sp),
                color = accentColor
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun glyph5x7(ch: Char): IntArray = when (ch) {
    'A' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001)
    'B' -> intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10001, 0b10001, 0b11110)
    'C' -> intArrayOf(0b01110, 0b10001, 0b10000, 0b10000, 0b10000, 0b10001, 0b01110)
    'D' -> intArrayOf(0b11110, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b11110)
    'E' -> intArrayOf(0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b11111)
    'F' -> intArrayOf(0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b10000)
    'G' -> intArrayOf(0b01110, 0b10001, 0b10000, 0b10111, 0b10001, 0b10001, 0b01110)
    'H' -> intArrayOf(0b10001, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001)
    'I' -> intArrayOf(0b01110, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110)
    'J' -> intArrayOf(0b00111, 0b00010, 0b00010, 0b00010, 0b10010, 0b10010, 0b01100)
    'K' -> intArrayOf(0b10001, 0b10010, 0b10100, 0b11000, 0b10100, 0b10010, 0b10001)
    'L' -> intArrayOf(0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b11111)
    'M' -> intArrayOf(0b10001, 0b11011, 0b10101, 0b10101, 0b10001, 0b10001, 0b10001)
    'N' -> intArrayOf(0b10001, 0b11001, 0b10101, 0b10011, 0b10001, 0b10001, 0b10001)
    'O' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110)
    'P' -> intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10000, 0b10000, 0b10000)
    'Q' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b10001, 0b10101, 0b10010, 0b01101)
    'R' -> intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10100, 0b10010, 0b10001)
    'S' -> intArrayOf(0b01111, 0b10000, 0b10000, 0b01110, 0b00001, 0b00001, 0b11110)
    'T' -> intArrayOf(0b11111, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100)
    'U' -> intArrayOf(0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110)
    'V' -> intArrayOf(0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01010, 0b00100)
    'W' -> intArrayOf(0b10001, 0b10001, 0b10001, 0b10101, 0b10101, 0b11011, 0b10001)
    'X' -> intArrayOf(0b10001, 0b10001, 0b01010, 0b00100, 0b01010, 0b10001, 0b10001)
    'Y' -> intArrayOf(0b10001, 0b10001, 0b01010, 0b00100, 0b00100, 0b00100, 0b00100)
    'Z' -> intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b10000, 0b11111)
    '0' -> intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110)
    '1' -> intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110)
    '2' -> intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b01000, 0b10000, 0b11111)
    '3' -> intArrayOf(0b11110, 0b00001, 0b00001, 0b01110, 0b00001, 0b00001, 0b11110)
    '4' -> intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010)
    '5' -> intArrayOf(0b11111, 0b10000, 0b10000, 0b11110, 0b00001, 0b00001, 0b11110)
    '6' -> intArrayOf(0b01110, 0b10000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110)
    '7' -> intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000)
    '8' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110)
    '9' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00001, 0b01110)
    '.' -> intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00100, 0b00100)
    ':' -> intArrayOf(0b00000, 0b00100, 0b00100, 0b00000, 0b00100, 0b00100, 0b00000)
    '-' -> intArrayOf(0b00000, 0b00000, 0b00000, 0b11111, 0b00000, 0b00000, 0b00000)
    '/' -> intArrayOf(0b00001, 0b00010, 0b00010, 0b00100, 0b01000, 0b01000, 0b10000)
    else -> intArrayOf(0, 0, 0, 0, 0, 0, 0)
}
