package com.avizbuds

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Single cobalt-blue accent calibrated for >= 4.5:1 contrast on unslop Ink Light & Dark ramps.
val AccentLight = Color(0xFF2563EB)
val AccentDark = Color(0xFF5B9BF8)

private val AvizLightScheme: ColorScheme
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    get() = expressiveLightColorScheme().copy(
        primary = AccentLight,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDBE6FD),
        onPrimaryContainer = Color(0xFF173A8A),
        secondary = Color(0xFF4B5565),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFECEFF4),
        onSecondaryContainer = Color(0xFF111827),
        tertiary = AccentLight,
        onTertiary = Color.White,
        background = Color(0xFFF5F7FA),
        onBackground = Color(0xFF111827),
        surface = Color(0xFFF5F7FA),
        onSurface = Color(0xFF111827),
        surfaceVariant = Color(0xFFECEFF4),
        onSurfaceVariant = Color(0xFF4B5565),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFF0F3F8),
        surfaceContainerHigh = Color(0xFFECEFF4),
        surfaceContainerHighest = Color(0xFFE2E6EE),
        outline = Color(0xFFCBD2DE),
        outlineVariant = Color(0x18111827)
    )

private val AvizDarkScheme: ColorScheme = darkColorScheme(
    primary = AccentDark,
    onPrimary = Color(0xFF0A1931),
    primaryContainer = Color(0xFF1A2942),
    onPrimaryContainer = Color(0xFFD2E4FF),
    secondary = Color(0xFFA3A9B8),
    onSecondary = Color(0xFF11141C),
    secondaryContainer = Color(0xFF1A1E28),
    onSecondaryContainer = Color(0xFFEEF0F5),
    tertiary = AccentDark,
    onTertiary = Color(0xFF0A1931),
    background = Color(0xFF0B0D14),
    onBackground = Color(0xFFEEF0F5),
    surface = Color(0xFF0B0D14),
    onSurface = Color(0xFFEEF0F5),
    surfaceVariant = Color(0xFF1A1E28),
    onSurfaceVariant = Color(0xFFA3A9B8),
    surfaceContainerLowest = Color(0xFF07090F),
    surfaceContainerLow = Color(0xFF11141C),
    surfaceContainer = Color(0xFF151923),
    surfaceContainerHigh = Color(0xFF1A1E28),
    surfaceContainerHighest = Color(0xFF232938),
    outline = Color(0xFF3A4254),
    outlineVariant = Color(0x1AEEF0F5)
)

private val AvizShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val AvizTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 36.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum"
    )
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AvizBudsM3ETheme(
    context: Context,
    darkTheme: Boolean = isSystemInDarkTheme(),
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val scheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> AvizDarkScheme
        else -> AvizLightScheme
    }

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = AvizShapes,
        typography = AvizTypography,
        content = content
    )
}
