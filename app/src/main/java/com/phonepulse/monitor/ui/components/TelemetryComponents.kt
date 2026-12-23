package com.phonepulse.monitor.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonepulse.monitor.data.model.HealthSeverity
import com.phonepulse.monitor.ui.MonitorTab
import com.phonepulse.monitor.ui.theme.AppDesignStyle
import com.phonepulse.monitor.ui.theme.FluidMotion
import com.phonepulse.monitor.ui.theme.LocalAppearance
import com.phonepulse.monitor.ui.theme.MotionSpeed
import com.phonepulse.monitor.ui.theme.PulseColors
import com.phonepulse.monitor.ui.theme.TabularNumberStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun FluidEntrance(
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val alphaAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(22f) }

    LaunchedEffect(Unit) {
        val staggerDelay = (index.coerceIn(0, 6) * 40L)
        if (staggerDelay > 0L) kotlinx.coroutines.delay(staggerDelay)
        alphaAnim.animateTo(1f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        val staggerDelay = (index.coerceIn(0, 6) * 40L)
        if (staggerDelay > 0L) kotlinx.coroutines.delay(staggerDelay)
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
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "pulse_emblem")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isBurstRunning) 1100 else 2800,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val breathe by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isBurstRunning) 750 else 2200,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )
    val colorShift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "color_shift"
    )

    val animatedLoad by animateFloatAsState(
        targetValue = loadRatio.coerceIn(0.15f, 1f),
        animationSpec = FluidMotion.gentleSpring(),
        label = "load_amp"
    )

    Canvas(
        modifier = modifier
            .size(width = 112.dp, height = 74.dp)
            .graphicsLayer {
                val s = if (isActive) breathe else 1f
                scaleX = s
                scaleY = s
            }
    ) {
        val w = size.width
        val h = size.height
        val centerY = h * 0.62f
        val peakHeight = h * (0.34f + 0.16f * animatedLoad)

        // Ambient soft halo behind the organic arch
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    PulseColors.CyanPrimary.copy(alpha = if (isBurstRunning) 0.30f else 0.18f),
                    PulseColors.TealAccent.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(w * 0.5f, h * 0.45f),
                radius = w * 0.55f
            ),
            radius = w * 0.55f,
            center = Offset(w * 0.5f, h * 0.45f)
        )

        // Flowing iridescent Gaussian-arch pulse curve inspired by modern fluid AI emblems
        val archPath = Path()
        val steps = 48
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = t * w
            val centered = (t - 0.5f) * 2.8f
            val bell = kotlin.math.exp((-centered * centered).toDouble()).toFloat()
            val ripple = if (isActive) {
                sin(t * 9f + phase) * 3.5.dp.toPx() * animatedLoad
            } else 0f
            val y = centerY - (bell * peakHeight) + ripple
            if (i == 0) archPath.moveTo(x, y) else archPath.lineTo(x, y)
        }

        val shiftX = w * (0.2f + 0.6f * colorShift)
        val gradientBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF0EA5E9).copy(alpha = 0.35f),
                PulseColors.CyanPrimary,
                PulseColors.TealAccent,
                Color(0xFFFBBF24),
                Color(0xFF38BDF8).copy(alpha = 0.4f)
            ),
            start = Offset(shiftX - w * 0.6f, 0f),
            end = Offset(shiftX + w * 0.6f, h)
        )

        // Soft outer glow stroke
        drawPath(
            path = archPath,
            brush = gradientBrush,
            style = Stroke(
                width = 14.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            ),
            alpha = 0.22f
        )
        // Main crisp fluid ribbon
        drawPath(
            path = archPath,
            brush = gradientBrush,
            style = Stroke(
                width = 6.5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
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
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && onClick != null && appearance.motionSpeed != MotionSpeed.REDUCED) 0.975f else 1f,
        animationSpec = FluidMotion.bouncySpring(),
        label = "card_press"
    )

    val shapeRadius = appearance.cornerStyle.radiusDp.dp
    val surfaceAlpha = when (appearance.designStyle) {
        AppDesignStyle.LIQUID_GLASS -> (1f - (appearance.translucencyPercent / 100f) * 0.42f).coerceIn(0.55f, 1f)
        AppDesignStyle.NOTHING_STYLE -> (1f - (appearance.translucencyPercent / 100f) * 0.25f).coerceIn(0.75f, 1f)
        AppDesignStyle.MATERIAL_3 -> (1f - (appearance.translucencyPercent / 100f) * 0.15f).coerceIn(0.85f, 1f)
    }
    val borderStroke = when (appearance.designStyle) {
        AppDesignStyle.LIQUID_GLASS -> BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.26f),
                    Color.White.copy(alpha = 0.05f),
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                )
            )
        )
        AppDesignStyle.NOTHING_STYLE -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f))
        AppDesignStyle.MATERIAL_3 -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .animateContentSize(animationSpec = FluidMotion.smoothSpring())
            .let { base ->
                if (onClick != null) {
                    base.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else base
            },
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
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(durationMillis = 300),
        label = "badge_color"
    )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = animatedColor.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = animatedColor,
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
        animationSpec = tween(400),
        label = "health_color"
    )
    val label = when (severity) {
        HealthSeverity.OPTIMAL -> "OPTIMAL"
        HealthSeverity.ELEVATED -> "ELEVATED"
        HealthSeverity.WARNING -> "ATTENTION"
        HealthSeverity.CRITICAL -> "CRITICAL"
    }

    val pulse = rememberInfiniteTransition(label = "health_dot")
    val dotScale by pulse.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_scale"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = color.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.28f))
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
                        .size(12.dp)
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        }
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.28f))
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
                    text = "SYSTEM STATUS • $label",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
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
    val animatedRatio by animateFloatAsState(
        targetValue = ratio.coerceIn(0f, 1f),
        animationSpec = FluidMotion.gentleSpring(),
        label = "usage_bar"
    )
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(350),
        label = "usage_bar_color"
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
                        colors = listOf(
                            animatedColor.copy(alpha = 0.78f),
                            animatedColor
                        )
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
    val cleanValues = values.filter { it.isFinite() }

    val tipPulse = rememberInfiniteTransition(label = "tip_pulse")
    val haloScale by tipPulse.animateFloat(
        initialValue = 1f,
        targetValue = 2.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_scale"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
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
                    radius = (3.5.dp * haloScale).toPx(),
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
                    lineColor.copy(alpha = 0.28f),
                    lineColor.copy(alpha = 0.01f)
                )
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        val lastPt = points.last()
        drawCircle(
            color = lineColor.copy(alpha = 0.22f),
            radius = (3.5.dp * haloScale).toPx(),
            center = lastPt
        )
        drawCircle(
            color = lineColor,
            radius = 3.5.dp.toPx(),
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
            animationSpec = FluidMotion.gentleSpring(),
            label = "metric_num"
        )
        "${v.roundToInt()}%"
    }

    val surfaceAlpha = when (appearance.designStyle) {
        AppDesignStyle.LIQUID_GLASS -> (1f - (appearance.translucencyPercent / 100f) * 0.42f).coerceIn(0.55f, 1f)
        AppDesignStyle.NOTHING_STYLE -> (1f - (appearance.translucencyPercent / 100f) * 0.25f).coerceIn(0.75f, 1f)
        AppDesignStyle.MATERIAL_3 -> (1f - (appearance.translucencyPercent / 100f) * 0.15f).coerceIn(0.85f, 1f)
    }
    val borderStroke = if (appearance.designStyle == AppDesignStyle.LIQUID_GLASS) {
        BorderStroke(
            1.dp,
            Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.05f))
            )
        )
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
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
        AppDesignStyle.LIQUID_GLASS -> (1f - (appearance.translucencyPercent / 100f) * 0.35f).coerceIn(0.62f, 0.98f)
        AppDesignStyle.NOTHING_STYLE -> 0.95f
        AppDesignStyle.MATERIAL_3 -> 0.97f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = dockAlpha),
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(
                1.dp,
                if (appearance.designStyle == AppDesignStyle.LIQUID_GLASS) {
                    Color.White.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp)
            ) {
                val pillWidth = maxWidth / tabs.size.coerceAtLeast(1)
                val indicatorOffset by animateDpAsState(
                    targetValue = pillWidth * selectedIndex,
                    animationSpec = FluidMotion.bouncySpring(),
                    label = "pill_slide"
                )

                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(pillWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    tabs.forEach { tab ->
                        val isSelected = tab == selectedTab
                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = tween(220),
                            label = "tab_tint"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected && appearance.motionSpeed != MotionSpeed.REDUCED) 1.08f else 0.96f,
                            animationSpec = FluidMotion.bouncySpring(),
                            label = "tab_scale"
                        )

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
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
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
