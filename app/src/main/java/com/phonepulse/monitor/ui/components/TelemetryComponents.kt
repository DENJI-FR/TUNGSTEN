package com.phonepulse.monitor.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonepulse.monitor.data.model.HealthSeverity
import com.phonepulse.monitor.data.model.TungstenFacts
import com.phonepulse.monitor.ui.MonitorTab
import com.phonepulse.monitor.ui.theme.AppDesignStyle
import com.phonepulse.monitor.ui.theme.FluidMotion
import com.phonepulse.monitor.ui.theme.LocalAppearance
import com.phonepulse.monitor.ui.theme.MotionSpeed
import com.phonepulse.monitor.ui.theme.PulseColors
import com.phonepulse.monitor.ui.theme.TabularNumberStyle
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun FluidEntrance(
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val appearance = LocalAppearance.current
    var alreadyShown by rememberSaveable { mutableStateOf(false) }

    if (appearance.motionSpeed == MotionSpeed.REDUCED || alreadyShown) {
        Box(modifier = modifier) { content() }
        return
    }

    val alphaAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(14f) }

    LaunchedEffect(Unit) {
        val duration = if (appearance.motionSpeed == MotionSpeed.SNAPPY) 140 else 220
        alphaAnim.animateTo(1f, tween(durationMillis = duration, easing = FastOutSlowInEasing))
        alreadyShown = true
    }
    LaunchedEffect(Unit) {
        offsetYAnim.animateTo(0f, FluidMotion.smoothSpring())
    }

    Box(
        modifier = modifier.graphicsLayer {
            alpha = alphaAnim.value
            translationY = offsetYAnim.value
        }
    ) {
        content()
    }
}

@Composable
fun FluidPulseEmblem(
    loadRatio: Float,
    isActive: Boolean,
    isBurstRunning: Boolean,
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val appearance = LocalAppearance.current
    if (appearance.designStyle == AppDesignStyle.NOTHING_STYLE) {
        NothingGlyphRing(
            loadRatio = loadRatio,
            isActive = isActive,
            isBurstRunning = isBurstRunning,
            onTap = onTap,
            modifier = modifier
        )
        return
    }
    val shouldAnimate = isActive && appearance.motionSpeed != MotionSpeed.REDUCED
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    val phase: Float
    val breathe: Float
    if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "pulse_emblem")
        val animPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (isBurstRunning) 1000 else 3000,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        val animBreathe by transition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (isBurstRunning) 800 else 2400,
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breathe"
        )
        phase = animPhase
        breathe = animBreathe
    } else {
        phase = 0f
        breathe = 1f
    }

    val animatedLoad by animateFloatAsState(
        targetValue = loadRatio.coerceIn(0.15f, 1f),
        animationSpec = FluidMotion.gentleSpring(),
        label = "load_amp"
    )

    Canvas(
        modifier = modifier
            .size(width = 110.dp, height = 70.dp)
            .graphicsLayer {
                scaleX = breathe
                scaleY = breathe
            }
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
        val w = size.width
        val h = size.height
        val centerY = h * 0.62f
        val peakHeight = h * (0.34f + 0.16f * animatedLoad)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primary.copy(alpha = if (isBurstRunning) 0.28f else 0.16f),
                    secondary.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                center = Offset(w * 0.5f, h * 0.45f),
                radius = w * 0.52f
            ),
            radius = w * 0.52f,
            center = Offset(w * 0.5f, h * 0.45f)
        )

        val archPath = Path()
        val steps = 32
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = t * w
            val centered = (t - 0.5f) * 2.8f
            val bell = exp((-centered * centered).toDouble()).toFloat()
            val ripple = if (shouldAnimate) {
                sin(t * 9f + phase) * 3.dp.toPx() * animatedLoad
            } else 0f
            val y = centerY - (bell * peakHeight) + ripple
            if (i == 0) archPath.moveTo(x, y) else archPath.lineTo(x, y)
        }

        val gradientBrush = Brush.linearGradient(
            colors = listOf(
                primary.copy(alpha = 0.4f),
                primary,
                secondary,
                Color(0xFFFBBF24),
                primary.copy(alpha = 0.45f)
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        )

        drawPath(
            path = archPath,
            brush = gradientBrush,
            style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            alpha = 0.20f
        )
        drawPath(
            path = archPath,
            brush = gradientBrush,
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun TelemetrySectionCard(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    badgeText: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val appearance = LocalAppearance.current
    val shapeRadius = appearance.cornerStyle.radiusDp.dp
    val surfaceAlpha = when (appearance.designStyle) {
        AppDesignStyle.LIQUID_GLASS -> (1f - (appearance.translucencyPercent / 100f) * 0.42f).coerceIn(0.55f, 1f)
        AppDesignStyle.NOTHING_STYLE -> 1f
        AppDesignStyle.MATERIAL_3 -> (1f - (appearance.translucencyPercent / 100f) * 0.15f).coerceIn(0.85f, 1f)
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline
    val borderStroke = remember(appearance.designStyle, primaryColor, outlineColor) {
        when (appearance.designStyle) {
            AppDesignStyle.LIQUID_GLASS -> BorderStroke(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.05f),
                        primaryColor.copy(alpha = 0.18f)
                    )
                )
            )
            AppDesignStyle.NOTHING_STYLE -> BorderStroke(1.dp, outlineColor)
            AppDesignStyle.MATERIAL_3 -> BorderStroke(1.dp, outlineColor.copy(alpha = 0.45f))
        }
    }

    val cardModifier = if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val pressScale by animateFloatAsState(
            targetValue = if (isPressed && appearance.motionSpeed != MotionSpeed.REDUCED) 0.98f else 1f,
            animationSpec = FluidMotion.bouncySpring(),
            label = "card_press"
        )
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    } else {
        modifier.fillMaxWidth()
    }

    Surface(
        modifier = cardModifier,
        shape = RoundedCornerShape(shapeRadius),
        color = MaterialTheme.colorScheme.surface.copy(alpha = surfaceAlpha),
        border = borderStroke
    ) {
        Column(
            modifier = Modifier.padding(appearance.tileSize.cardPaddingDp.dp),
            verticalArrangement = Arrangement.spacedBy(appearance.tileSize.spacingDp.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = if (appearance.designStyle == AppDesignStyle.NOTHING_STYLE) title.uppercase() else title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!badgeText.isNullOrBlank()) {
                    StatusBadge(text = badgeText, color = badgeColor)
                }
            }
            content()
        }
    }
}

@Composable
fun StatusBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun HealthStatusBanner(
    severity: HealthSeverity,
    summary: String,
    modifier: Modifier = Modifier
) {
    val targetColor = when (severity) {
        HealthSeverity.OPTIMAL -> PulseColors.EmeraldOk
        HealthSeverity.ELEVATED -> PulseColors.AmberWarn
        HealthSeverity.WARNING -> PulseColors.AmberWarn
        HealthSeverity.CRITICAL -> PulseColors.CoralCrit
    }
    val color by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(300),
        label = "health_color"
    )
    val label = when (severity) {
        HealthSeverity.OPTIMAL -> "OPTIMAL"
        HealthSeverity.ELEVATED -> "ELEVATED"
        HealthSeverity.WARNING -> "ATTENTION"
        HealthSeverity.CRITICAL -> "CRITICAL"
    }

    val appearance = LocalAppearance.current
    val radius = appearance.cornerStyle.radiusDp.dp
    val isNothing = appearance.designStyle == AppDesignStyle.NOTHING_STYLE

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(radius),
        color = if (isNothing) MaterialTheme.colorScheme.surface else color.copy(alpha = 0.10f),
        border = BorderStroke(
            1.dp,
            if (isNothing) MaterialTheme.colorScheme.outline else color.copy(alpha = 0.28f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.26f))
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isNothing) "STATUS • $label" else "SYSTEM STATUS • $label",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.0.sp
                    ),
                    color = color
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun UsageProgressBar(
    ratio: Float,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    if (LocalAppearance.current.designStyle == AppDesignStyle.NOTHING_STYLE) {
        NothingDotBar(ratio = ratio, activeColor = color, modifier = modifier)
        return
    }
    val animatedRatio by animateFloatAsState(
        targetValue = ratio.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 250),
        label = "usage_bar"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedRatio)
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(color.copy(alpha = 0.78f), color)
                    )
                )
        )
    }
}

@Composable
fun SparklineChart(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    minValue: Float? = null,
    maxValue: Float? = null
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
    val cleanValues = remember(values) { values.filter { it.isFinite() } }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        val w = size.width
        val h = size.height

        drawLine(
            color = gridColor,
            start = Offset(0f, h * 0.5f),
            end = Offset(w, h * 0.5f),
            strokeWidth = 1.dp.toPx()
        )

        if (cleanValues.size < 2) {
            if (cleanValues.size == 1) {
                drawCircle(
                    color = lineColor.copy(alpha = 0.25f),
                    radius = 6.dp.toPx(),
                    center = Offset(w, h * 0.5f)
                )
                drawCircle(
                    color = lineColor,
                    radius = 3.dp.toPx(),
                    center = Offset(w, h * 0.5f)
                )
            }
            return@Canvas
        }

        val dataMin = minValue ?: (cleanValues.minOrNull() ?: 0f)
        val dataMax = maxValue ?: (cleanValues.maxOrNull() ?: 100f)
        val span = (dataMax - dataMin).takeIf { it > 0.001f } ?: 1f

        val stepX = w / (cleanValues.size - 1).coerceAtLeast(1)
        val padY = 5.dp.toPx()
        val usableH = (h - padY * 2f).coerceAtLeast(1f)

        val points = cleanValues.mapIndexed { index, value ->
            val norm = ((value - dataMin) / span).coerceIn(0f, 1f)
            Offset(
                x = index * stepX,
                y = h - padY - (norm * usableH)
            )
        }

        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val midX = (p0.x + p1.x) * 0.5f
                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.25f),
                    lineColor.copy(alpha = 0.01f)
                )
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        val lastPt = points.last()
        drawCircle(
            color = lineColor.copy(alpha = 0.24f),
            radius = 6.dp.toPx(),
            center = lastPt
        )
        drawCircle(
            color = lineColor,
            radius = 3.2.dp.toPx(),
            center = lastPt
        )
    }
}

@Composable
fun SpecRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    showDivider: Boolean = true
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(0.46f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = value,
                style = TabularNumberStyle.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = valueColor,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.54f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            )
        }
    }
}

@Composable
fun SparklineMetricCard(
    title: String,
    primaryValue: String,
    subtitle: String,
    values: List<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier,
    minValue: Float? = null,
    maxValue: Float? = null,
    animatedNumericPercent: Float? = null
) {
    val appearance = LocalAppearance.current
    val animatedNum = animatedNumericPercent?.let {
        val v by animateFloatAsState(
            targetValue = it.coerceIn(0f, 100f),
            animationSpec = tween(220),
            label = "metric_num"
        )
        "${v.roundToInt()}%"
    }

    val surfaceAlpha = when (appearance.designStyle) {
        AppDesignStyle.LIQUID_GLASS -> (1f - (appearance.translucencyPercent / 100f) * 0.42f).coerceIn(0.55f, 1f)
        AppDesignStyle.NOTHING_STYLE -> 1f
        AppDesignStyle.MATERIAL_3 -> (1f - (appearance.translucencyPercent / 100f) * 0.15f).coerceIn(0.85f, 1f)
    }
    val outlineColor = MaterialTheme.colorScheme.outline
    val borderStroke = remember(appearance.designStyle, outlineColor) {
        when (appearance.designStyle) {
            AppDesignStyle.LIQUID_GLASS -> BorderStroke(
                1.dp,
                Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.05f))
                )
            )
            AppDesignStyle.NOTHING_STYLE -> BorderStroke(1.dp, outlineColor)
            AppDesignStyle.MATERIAL_3 -> BorderStroke(1.dp, outlineColor.copy(alpha = 0.55f))
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(appearance.cornerStyle.radiusDp.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = surfaceAlpha),
        border = borderStroke
    ) {
        Column(
            modifier = Modifier.padding((appearance.tileSize.cardPaddingDp - 2).coerceAtLeast(10).dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = animatedNum ?: primaryValue,
                style = TabularNumberStyle.copy(
                    fontSize = appearance.tileSize.metricFontSp.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            SparklineChart(
                values = values,
                lineColor = accentColor,
                minValue = minValue,
                maxValue = maxValue
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ColorCirclePicker(
    selectedColor: Color,
    onColorSelected: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val initialHsv = remember(selectedColor) {
        val arr = FloatArray(3)
        android.graphics.Color.colorToHSV(selectedColor.toArgb(), arr)
        Triple(arr[0], arr[1], arr[2])
    }
    var hue by remember { mutableFloatStateOf(initialHsv.first) }
    var sat by remember { mutableFloatStateOf(initialHsv.second) }
    var value by remember { mutableFloatStateOf(initialHsv.third.coerceAtLeast(0.35f)) }

    // Sync external preset taps into the wheel
    LaunchedEffect(selectedColor) {
        val arr = FloatArray(3)
        android.graphics.Color.colorToHSV(selectedColor.toArgb(), arr)
        hue = arr[0]
        sat = arr[1]
        value = arr[2].coerceAtLeast(0.25f)
    }

    var wheelSize by remember { mutableStateOf(IntSize.Zero) }

    fun emitColor(h: Float, s: Float, v: Float) {
        val argbInt = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
        onColorSelected(argbInt.toLong() and 0xFFFFFFFFL)
    }

    fun updateFromOffset(offset: Offset) {
        if (wheelSize.width <= 0 || wheelSize.height <= 0) return
        val cx = wheelSize.width / 2f
        val cy = wheelSize.height / 2f
        val radius = minOf(cx, cy).coerceAtLeast(1f)
        val dx = offset.x - cx
        val dy = offset.y - cy
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtMost(radius)
        val angleRad = atan2(dy.toDouble(), dx.toDouble())
        var angleDeg = Math.toDegrees(angleRad).toFloat()
        if (angleDeg < 0f) angleDeg += 360f
        hue = angleDeg
        sat = (dist / radius).coerceIn(0f, 1f)
        emitColor(hue, sat, value)
    }

    val previewColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
    val hexText = String.format("#%06X", 0xFFFFFF and previewColor.toArgb())

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(210.dp)
                .onSizeChanged { wheelSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { pos -> updateFromOffset(pos) }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        updateFromOffset(change.position)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)

                val hueColors = listOf(
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(0f, 1f, value))),
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(60f, 1f, value))),
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(120f, 1f, value))),
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(180f, 1f, value))),
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(240f, 1f, value))),
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(300f, 1f, value))),
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(360f, 1f, value)))
                )

                // Hue sweep gradient circle
                drawCircle(
                    brush = Brush.sweepGradient(colors = hueColors, center = center),
                    radius = r,
                    center = center
                )

                // Center saturation blend (white scaled by current value -> transparent)
                val centerShade = Color(
                    red = value,
                    green = value,
                    blue = value,
                    alpha = 1f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(centerShade, Color.Transparent),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center
                )

                // Crisp rim border
                drawCircle(
                    color = Color.White.copy(alpha = 0.18f),
                    radius = r,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Selector reticle
                val rad = Math.toRadians(hue.toDouble())
                val selectorX = center.x + (r * sat * cos(rad)).toFloat()
                val selectorY = center.y + (r * sat * sin(rad)).toFloat()
                drawCircle(
                    color = Color.Black.copy(alpha = 0.55f),
                    radius = 11.dp.toPx(),
                    center = Offset(selectorX, selectorY),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawCircle(
                    color = previewColor,
                    radius = 8.5.dp.toPx(),
                    center = Offset(selectorX, selectorY)
                )
                drawCircle(
                    color = Color.White,
                    radius = 9.dp.toPx(),
                    center = Offset(selectorX, selectorY),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = previewColor,
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.45f)),
                modifier = Modifier.size(34.dp)
            ) {}
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Shade & Brightness",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = "$hexText • ${(value * 100f).roundToInt()}%",
                        style = TabularNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = previewColor
                    )
                }
                Slider(
                    value = value,
                    onValueChange = { v ->
                        value = v.coerceIn(0.22f, 1f)
                        emitColor(hue, sat, value)
                    },
                    valueRange = 0.22f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = previewColor,
                        activeTrackColor = previewColor
                    )
                )
            }
        }
    }
}

@Composable
fun TungstenElementLabDialog(
    onDismiss: () -> Unit,
    onApplyFilamentGlow: () -> Unit
) {
    var factIndex by remember { mutableIntStateOf(0) }
    val fact = TungstenFacts.all[factIndex % TungstenFacts.all.size]

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(26.dp),
        icon = {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFFFB454).copy(alpha = 0.16f),
                border = BorderStroke(1.dp, Color(0xFFFFB454).copy(alpha = 0.55f)),
                modifier = Modifier.size(64.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "74",
                        style = TabularNumberStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        color = Color(0xFFFFB454)
                    )
                    Text(
                        text = "W",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = Color.White
                    )
                    Text(
                        text = "183.84",
                        style = TabularNumberStyle.copy(fontSize = 9.sp),
                        color = Color(0xFFFDE68A)
                    )
                }
            }
        },
        title = {
            Text(
                text = "Wolfram Secret Lab",
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Science,
                                    contentDescription = null,
                                    tint = Color(0xFFFFB454),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = fact.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontSize = 14.sp
                                )
                            }
                            StatusBadge(text = fact.metricBadge, color = Color(0xFFFFB454))
                        }
                        Text(
                            text = fact.detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { factIndex = (factIndex + 1) % TungstenFacts.all.size },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Next Fact (${factIndex + 1}/${TungstenFacts.all.size})")
                    }
                }

                Button(
                    onClick = {
                        onApplyFilamentGlow()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFFB454).copy(alpha = 0.22f),
                        contentColor = Color(0xFFFFB454)
                    )
                ) {
                    Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ignite 3,422°C Filament Theme")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun FloatingPillBottomBar(
    tabs: List<MonitorTab>,
    selectedTab: MonitorTab,
    tabIcon: (MonitorTab) -> ImageVector,
    onSelectTab: (MonitorTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalAppearance.current
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val dockAlpha = when (appearance.designStyle) {
        AppDesignStyle.LIQUID_GLASS -> (1f - (appearance.translucencyPercent / 100f) * 0.35f).coerceIn(0.65f, 0.98f)
        AppDesignStyle.NOTHING_STYLE -> 0.98f
        AppDesignStyle.MATERIAL_3 -> 0.98f
    }
    val isNothing = appearance.designStyle == AppDesignStyle.NOTHING_STYLE

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (isNothing) 18.dp else 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = dockAlpha),
            tonalElevation = if (isNothing) 0.dp else 8.dp,
            shadowElevation = if (isNothing) 2.dp else 12.dp,
            border = BorderStroke(
                1.dp,
                when (appearance.designStyle) {
                    AppDesignStyle.LIQUID_GLASS -> Color.White.copy(alpha = 0.16f)
                    AppDesignStyle.NOTHING_STYLE -> MaterialTheme.colorScheme.outline
                    AppDesignStyle.MATERIAL_3 -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            ) {
                val pillWidth = maxWidth / tabs.size.coerceAtLeast(1)
                val indicatorOffset by animateDpAsState(
                    targetValue = pillWidth * selectedIndex,
                    animationSpec = if (appearance.motionSpeed == MotionSpeed.REDUCED) {
                        tween(0)
                    } else {
                        FluidMotion.bouncySpring()
                    },
                    label = "pill_slide"
                )

                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(pillWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isNothing) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f)
                            }
                        )
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    tabs.forEach { tab ->
                        val isSelected = tab == selectedTab
                        val contentColor = if (isSelected) {
                            if (isNothing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onSelectTab(tab) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = tabIcon(tab),
                                contentDescription = tab.title,
                                tint = contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

fun thresholdColor(percent: Float): Color = when {
    percent >= 90f -> PulseColors.CoralCrit
    percent >= 75f -> PulseColors.AmberWarn
    else -> PulseColors.EmeraldOk
}
