package com.ysp.player.core.designsystem

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object YspColors {
    val Obsidian = Color(0xFF0C0C0F)
    val Surface1 = Color(0xFF15151A)
    val Surface2 = Color(0xFF1F1F27)
    val Surface3 = Color(0xFF2A2A35)
    val Border = Color(0xFF2A2A36)

    val Crimson = Color(0xFFFF3B5C)
    val CrimsonContainer = Color(0xFF42121D)
    val Amber = Color(0xFFFFB020)
    val AmberContainer = Color(0xFF3A290D)
    val Emerald = Color(0xFF22C55E)
    val EmeraldContainer = Color(0xFF0E2F1B)

    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF71717A)
}

private val YspDarkColorScheme = darkColorScheme(
    primary = YspColors.Crimson,
    onPrimary = Color.White,
    primaryContainer = YspColors.CrimsonContainer,
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = YspColors.Amber,
    onSecondary = Color(0xFF1E1300),
    secondaryContainer = YspColors.AmberContainer,
    onSecondaryContainer = Color(0xFFFFE1A8),
    tertiary = YspColors.Emerald,
    onTertiary = Color(0xFF00210B),
    background = YspColors.Obsidian,
    onBackground = YspColors.TextPrimary,
    surface = YspColors.Surface1,
    onSurface = YspColors.TextPrimary,
    surfaceVariant = YspColors.Surface2,
    onSurfaceVariant = YspColors.TextSecondary,
    surfaceContainerLowest = YspColors.Obsidian,
    surfaceContainerLow = YspColors.Surface1,
    surfaceContainer = YspColors.Surface2,
    surfaceContainerHigh = YspColors.Surface3,
    outline = YspColors.Border,
    outlineVariant = Color(0xFF22222C),
    error = Color(0xFFFF5A6E),
    onError = Color.White
)

private val YspTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun YspTheme(
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context).copy(
            background = YspColors.Obsidian
        )
    } else {
        YspDarkColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = YspTypography,
        content = content
    )
}
