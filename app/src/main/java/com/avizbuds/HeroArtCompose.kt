package com.avizbuds

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pure Compose Canvas matte vector hero illustrations for Aviz 180 (earbuds with open case),
 * OnePlus Bullets Wireless Z2 (sculpted neckband with pods & magnetic buds), and headphones.
 * Adapts automatically to Light & Dark mode with one single accent dot.
 */
@Composable
fun DeviceHeroArt(
    kind: DeviceKind,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme()
) {
    val accent = MaterialTheme.colorScheme.primary
    val shellTop = if (darkTheme) Color(0xFF3B4459) else Color(0xFFFFFFFF)
    val shellBot = if (darkTheme) Color(0xFF222836) else Color(0xFFE5E9F0)
    val band = if (darkTheme) Color(0xFF2A3142) else Color(0xFFCFD5DF)
    val cavity = if (darkTheme) Color(0xFF131722) else Color(0xFFDCE2EB)
    val outline = if (darkTheme) Color(0xFF63708A) else Color(0xFF9AA3B2)
    val highlight = if (darkTheme) Color(0x5CEEF0F5) else Color(0xC0FFFFFF)
    val tip = if (darkTheme) Color(0xFF475169) else Color(0xFFC3CBD8)
    val shadow = if (darkTheme) Color(0x78000000) else Color(0x1C111827)

    Canvas(modifier = modifier) {
        val designW = 240f
        val designH = 150f
        val scale = minOf(size.width / designW, size.height / designH)
        val dx = (size.width - designW * scale) / 2f
        val dy = (size.height - designH * scale) / 2f

        withTransform({
            translate(left = dx, top = dy)
            scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
        }) {
            when (kind) {
                DeviceKind.BUDS -> drawAvizCase(shellTop, shellBot, cavity, outline, highlight, tip, shadow, accent)
                DeviceKind.NECKBAND -> drawNeckband(shellTop, shellBot, band, outline, highlight, tip, shadow, accent)
                DeviceKind.HEADPHONES -> drawHeadphones(shellTop, shellBot, band, outline, highlight, shadow, accent)
            }
        }
    }
}

private fun DrawScope.drawAvizCase(
    shellTop: Color, shellBot: Color, cavity: Color, outline: Color,
    highlight: Color, tip: Color, shadow: Color, accent: Color
) {
    val vGrad = Brush.verticalGradient(listOf(shellTop, shellBot), startY = 16f, endY = 134f)
    // Contact shadow
    drawOval(color = shadow, topLeft = Offset(62f, 131f), size = Size(116f, 12f))

    // Open charging lid
    drawRoundRect(brush = vGrad, topLeft = Offset(70f, 16f), size = Size(100f, 64f), cornerRadius = CornerRadius(29f, 29f))
    drawRoundRect(color = outline, topLeft = Offset(70f, 16f), size = Size(100f, 64f), cornerRadius = CornerRadius(29f, 29f), style = Stroke(2f))
    drawRoundRect(color = cavity, topLeft = Offset(79f, 25f), size = Size(82f, 49f), cornerRadius = CornerRadius(21f, 21f))
    drawArc(
        color = highlight, startAngle = 202f, sweepAngle = 136f, useCenter = false,
        topLeft = Offset(77f, 20f), size = Size(86f, 32f), style = Stroke(1.6f, cap = StrokeCap.Round)
    )

    // Left & right earbuds
    drawEarbud(96f, 54f, -13f, false, shellTop, shellBot, outline, highlight, tip)
    drawEarbud(144f, 54f, 13f, true, shellTop, shellBot, outline, highlight, tip)

    // Lower charging case body
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(shellTop, shellBot), startY = 70f, endY = 134f),
        topLeft = Offset(68f, 70f), size = Size(104f, 64f), cornerRadius = CornerRadius(29f, 29f)
    )
    drawRoundRect(color = cavity, topLeft = Offset(72f, 68f), size = Size(96f, 12f), cornerRadius = CornerRadius(6f, 6f))
    drawRoundRect(color = outline, topLeft = Offset(68f, 70f), size = Size(104f, 64f), cornerRadius = CornerRadius(29f, 29f), style = Stroke(2f))

    // Seam & thumb scoop notch
    drawLine(outline, Offset(72f, 78f), Offset(102f, 78f), strokeWidth = 1.6f)
    drawLine(outline, Offset(138f, 78f), Offset(168f, 78f), strokeWidth = 1.6f)
    drawRoundRect(color = cavity, topLeft = Offset(102f, 74f), size = Size(36f, 10f), cornerRadius = CornerRadius(5f, 5f))
    drawRoundRect(color = outline, topLeft = Offset(102f, 74f), size = Size(36f, 10f), cornerRadius = CornerRadius(5f, 5f), style = Stroke(1.3f))
    drawLine(highlight, Offset(86f, 92f), Offset(154f, 92f), strokeWidth = 1.5f, cap = StrokeCap.Round)

    // Single accent LED
    drawCircle(color = accent, radius = 3.2f, center = Offset(120f, 106f))
}

private fun DrawScope.drawEarbud(
    cx: Float, cy: Float, tiltDeg: Float, mirror: Boolean,
    shellTop: Color, shellBot: Color, outline: Color, highlight: Color, tip: Color
) {
    val dir = if (mirror) 1f else -1f
    val hGrad = Brush.horizontalGradient(listOf(shellTop, shellBot), startX = -6f, endX = 6f)
    val vGrad = Brush.verticalGradient(listOf(shellTop, shellBot), startY = -15f, endY = 11f)

    translate(left = cx, top = cy) {
        rotate(degrees = tiltDeg, pivot = Offset.Zero) {
            // Stem
            drawRoundRect(brush = hGrad, topLeft = Offset(-5.2f, 4f), size = Size(10.4f, 32f), cornerRadius = CornerRadius(5f, 5f))
            drawRoundRect(color = outline, topLeft = Offset(-5.2f, 4f), size = Size(10.4f, 32f), cornerRadius = CornerRadius(5f, 5f), style = Stroke(1.8f))
            // Acoustic head
            drawRoundRect(brush = vGrad, topLeft = Offset(-14f + dir * 2.5f, -15f), size = Size(28f, 26f), cornerRadius = CornerRadius(13f, 13f))
            drawRoundRect(color = outline, topLeft = Offset(-14f + dir * 2.5f, -15f), size = Size(28f, 26f), cornerRadius = CornerRadius(13f, 13f), style = Stroke(1.8f))
            // Silicone tip
            translate(left = dir * 13.5f, top = -2f) {
                rotate(degrees = dir * 18f, pivot = Offset.Zero) {
                    drawOval(color = tip, topLeft = Offset(-5.5f, -8.5f), size = Size(11f, 17f))
                    drawOval(color = outline, topLeft = Offset(-5.5f, -8.5f), size = Size(11f, 17f), style = Stroke(1.4f))
                }
            }
            // Grille + stem highlight
            drawOval(color = tip, topLeft = Offset(-3f + dir * 2.5f, -6f), size = Size(6f, 6f))
            drawLine(highlight, Offset(-1.8f, 11f), Offset(-1.8f, 26f), strokeWidth = 1.4f, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawNeckband(
    shellTop: Color, shellBot: Color, band: Color, outline: Color,
    highlight: Color, tip: Color, shadow: Color, accent: Color
) {
    val hGrad = Brush.horizontalGradient(listOf(shellTop, shellBot), startX = -9f, endX = 9f)
    val vGrad = Brush.verticalGradient(listOf(shellTop, shellBot), startY = -10.5f, endY = 10.5f)

    drawOval(color = shadow, topLeft = Offset(78f, 131f), size = Size(84f, 10f))

    val leftDrop = Path().apply { moveTo(64f, 88f); cubicTo(60f, 112f, 78f, 122f, 102f, 118f) }
    val rightDrop = Path().apply { moveTo(176f, 88f); cubicTo(180f, 112f, 162f, 122f, 138f, 118f) }
    drawPath(leftDrop, color = band, style = Stroke(4.2f, cap = StrokeCap.Round))
    drawPath(rightDrop, color = band, style = Stroke(4.2f, cap = StrokeCap.Round))

    val collar = Path().apply {
        moveTo(60f, 78f)
        cubicTo(34f, 34f, 72f, 14f, 120f, 14f)
        cubicTo(168f, 14f, 206f, 34f, 180f, 78f)
    }
    drawPath(collar, color = outline, style = Stroke(14.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(collar, color = band, style = Stroke(11f, cap = StrokeCap.Round, join = StrokeJoin.Round))

    val collarHi = Path().apply {
        moveTo(74f, 30f)
        cubicTo(90f, 18f, 150f, 18f, 166f, 30f)
    }
    drawPath(collarHi, color = highlight, style = Stroke(1.6f, cap = StrokeCap.Round))

    // Left battery module
    translate(left = 61f, top = 81f) {
        rotate(-14f, Offset.Zero) {
            drawRoundRect(hGrad, Offset(-9f, -19f), Size(18f, 38f), CornerRadius(8.5f, 8.5f))
            drawRoundRect(outline, Offset(-9f, -19f), Size(18f, 38f), CornerRadius(8.5f, 8.5f), style = Stroke(1.9f))
            drawLine(highlight, Offset(-4f, -11f), Offset(-4f, 9f), strokeWidth = 1.4f, cap = StrokeCap.Round)
        }
    }

    // Right inline control module
    translate(left = 179f, top = 81f) {
        rotate(14f, Offset.Zero) {
            drawRoundRect(hGrad, Offset(-9f, -19f), Size(18f, 38f), CornerRadius(8.5f, 8.5f))
            drawRoundRect(outline, Offset(-9f, -19f), Size(18f, 38f), CornerRadius(8.5f, 8.5f), style = Stroke(1.9f))
            drawLine(outline, Offset(9.5f, -9f), Offset(9.5f, -3f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(outline, Offset(9.5f, 1f), Offset(9.5f, 7f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawCircle(accent, radius = 2.3f, center = Offset(0f, -11f))
        }
    }

    // Magnetic earbuds
    listOf(104f to false, 136f to true).forEach { (cx, mirror) ->
        val dir = if (mirror) 1f else -1f
        translate(left = cx, top = 117f) {
            drawRoundRect(tip, Offset(-dir * 13.5f - 3f, -11.5f), Size(6f, 23f), CornerRadius(3f, 3f))
            drawRoundRect(vGrad, Offset(-11f, -10.5f), Size(22f, 21f), CornerRadius(10f, 10f))
            drawRoundRect(outline, Offset(-11f, -10.5f), Size(22f, 21f), CornerRadius(10f, 10f), style = Stroke(1.8f))
            drawOval(tip, Offset(dir * 10.5f - 5.5f, -7.5f), Size(11f, 15f))
            drawOval(outline, Offset(dir * 10.5f - 5.5f, -7.5f), Size(11f, 15f), style = Stroke(1.4f))
            drawLine(highlight, Offset(-5f, -6f), Offset(5f, -6f), strokeWidth = 1.4f, cap = StrokeCap.Round)
        }
    }
    drawLine(accent, Offset(120f, 108f), Offset(120f, 126f), strokeWidth = 1.8f, cap = StrokeCap.Round)
}

private fun DrawScope.drawHeadphones(
    shellTop: Color, shellBot: Color, band: Color, outline: Color,
    highlight: Color, shadow: Color, accent: Color
) {
    val vGrad = Brush.verticalGradient(listOf(shellTop, shellBot), startY = 72f, endY = 120f)
    drawOval(shadow, Offset(72f, 129f), Size(96f, 12f))
    drawArc(outline, 180f, 180f, false, Offset(66f, 22f), Size(108f, 108f), style = Stroke(12f, cap = StrokeCap.Round))
    drawArc(band, 180f, 180f, false, Offset(66f, 22f), Size(108f, 108f), style = Stroke(8.5f, cap = StrokeCap.Round))
    listOf(66f, 174f).forEach { x ->
        drawRoundRect(vGrad, Offset(x - 16f, 72f), Size(32f, 48f), CornerRadius(15f, 15f))
        drawRoundRect(outline, Offset(x - 16f, 72f), Size(32f, 48f), CornerRadius(15f, 15f), style = Stroke(2f))
        drawLine(highlight, Offset(x - 7f, 84f), Offset(x - 7f, 108f), strokeWidth = 1.4f, cap = StrokeCap.Round)
    }
    drawCircle(accent, radius = 2.6f, center = Offset(174f, 110f))
}

/**
 * Big Material 3 Expressive wavy battery ring (CircularWavyProgressIndicator from M3E 1.6.0-alpha03)
 * with centered tabular percentage and quiet caption.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveBatteryRing(
    level: Int,
    caption: String,
    ringSize: Dp = 152.dp,
    strokeWidth: Dp = 10.dp,
    percentSize: TextUnit = 34.sp,
    captionSize: TextUnit = 12.sp,
    animateOnEnter: Boolean = true,
    modifier: Modifier = Modifier
) {
    val target = if (level in 0..100) level / 100f else 0f
    val anim = remember(level) { Animatable(if (animateOnEnter && level in 0..100) 0f else target) }
    LaunchedEffect(level, animateOnEnter) {
        if (animateOnEnter && level in 0..100) {
            anim.animateTo(target, animationSpec = spring(dampingRatio = 0.78f, stiffness = 220f))
        } else {
            anim.snapTo(target)
        }
    }

    val strokePx = with(androidx.compose.ui.platform.LocalDensity.current) { strokeWidth.toPx() }
    val stroke = remember(strokePx) { Stroke(width = strokePx, cap = StrokeCap.Round) }

    Box(modifier = modifier.size(ringSize), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { anim.value },
            modifier = Modifier.fillMaxSize(),
            color = if (level in 0..100) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            stroke = stroke,
            trackStroke = stroke,
            amplitude = { p -> if (p > 0.02f && p < 0.98f) 0.55f else 0f },
            wavelength = 28.dp
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (level in 0..100) "$level%" else "—",
                fontSize = percentSize,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.5).sp,
                color = if (level in 0..100) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.displaySmall
            )
            Text(
                text = caption,
                fontSize = captionSize,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}
