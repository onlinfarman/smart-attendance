package com.smartattendance.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// KPITB reference green.
val GreenPrimary = Color(0xFF1B7A3D)
val GreenDark = Color(0xFF145C2E)
val GreenLight = Color(0xFF2E9E4F)
val GreenSurface = Color(0xFFE8F5EC)
val OrangePrimary = Color(0xFFE8862E)
val OrangeSurface = Color(0xFFFDF0E0)

private val LightColors = lightColorScheme(
    primary = GreenPrimary,
    onPrimary = Color.White,
    primaryContainer = GreenSurface,
    onPrimaryContainer = GreenDark,
    secondary = GreenLight,
    onSecondary = Color.White,
    secondaryContainer = GreenSurface,
    tertiary = OrangePrimary,
    background = Color(0xFFF7F8F7),
    surface = Color.White,
    onSurface = Color(0xFF1A1C1A),
    error = Color(0xFFC62828)
)

private val DarkColors = darkColorScheme(
    primary = GreenLight,
    onPrimary = Color(0xFF00330F),
    primaryContainer = GreenDark,
    onPrimaryContainer = Color(0xFFD8F0DF),
    secondary = GreenLight,
    tertiary = OrangePrimary,
    background = Color(0xFF121412),
    surface = Color(0xFF1C1F1C),
    onSurface = Color(0xFFE8EAE8)
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 20.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 16.sp
    ),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 14.sp),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 14.sp
    )
)

@Composable
fun SmartAttendanceTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}
