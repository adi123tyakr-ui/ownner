package com.jarvisx.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object JX {
    val Navy = Color(0xFF070B1A)
    val Navy2 = Color(0xFF0D1430)
    val Card = Color(0xFF111A3A)
    val Card2 = Color(0xFF16214A)
    val Cyan = Color(0xFF22D3EE)
    val Blue = Color(0xFF3B82F6)
    val Violet = Color(0xFF7C3AED)
    val Green = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFF87171)
    val Text = Color(0xFFE6EDFF)
    val Muted = Color(0xFF8B97C3)
    val Line = Color(0xFF223065)
    val glow = Brush.linearGradient(listOf(Cyan, Blue))
    val bg = Brush.verticalGradient(listOf(Navy2, Navy))
}

private val scheme = darkColorScheme(
    primary = JX.Cyan, onPrimary = JX.Navy, secondary = JX.Blue, onSecondary = Color.White, tertiary = JX.Violet,
    background = JX.Navy, onBackground = JX.Text, surface = JX.Card, onSurface = JX.Text, surfaceVariant = JX.Card2,
    onSurfaceVariant = JX.Muted, error = JX.Red, outline = JX.Line, surfaceContainer = JX.Card, surfaceContainerHigh = JX.Card2,
)

private val type = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = 0.5.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 1.sp),
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = type, content = content)
