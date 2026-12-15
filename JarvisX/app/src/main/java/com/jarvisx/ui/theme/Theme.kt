package com.jarvisx.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** One semantic colour set. Every screen reads colours only through [JX], never literal hex values. */
data class Palette(
    val dark: Boolean,
    val bg: Long, val bg2: Long, val card: Long, val elevated: Long,
    val text: Long, val text2: Long, val muted: Long, val line: Long,
    val primary: Long, val onPrimary: Long,
    val success: Long, val warning: Long, val error: Long, val purple: Long, val cyan: Long, val orange: Long,
)

object Palettes {
    val Dark = Palette(true, 0xFF0B1020, 0xFF111A2E, 0xFF17233A, 0xFF1D2B45, 0xFFFFFFFF, 0xFFC0CADB, 0xFFA0AEC0, 0xFF2A3A5C,
        0xFF60A5FA, 0xFF0B1020, 0xFF34D399, 0xFFFBBF24, 0xFFFB7185, 0xFFA78BFA, 0xFF22D3EE, 0xFFFB923C)
    val Light = Palette(false, 0xFFF6F8FC, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFEEF2F9, 0xFF172033, 0xFF526078, 0xFF5B6576, 0xFFD9E0EC,
        0xFF2563EB, 0xFFFFFFFF, 0xFF15803D, 0xFFB45309, 0xFFDC2626, 0xFF7C3AED, 0xFF0E7490, 0xFFC2410C)
}

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/**
 * Theme-aware colour access. The names are kept from the first version so existing screens keep working;
 * each one now resolves to a semantic colour of the active palette.
 */
object JX {
    internal var p by mutableStateOf(Palettes.Dark)
    val isDark get() = p.dark
    val Navy get() = Color(p.bg)
    val Navy2 get() = Color(p.bg2)
    val Card get() = Color(p.card)
    val Card2 get() = Color(p.elevated)
    val Text get() = Color(p.text)
    val Text2 get() = Color(p.text2)
    val Muted get() = Color(p.muted)
    val Line get() = Color(p.line)
    val Blue get() = Color(p.primary)
    val Primary get() = Color(p.primary)
    val OnPrimary get() = Color(p.onPrimary)
    val Cyan get() = Color(p.cyan)
    val Violet get() = Color(p.purple)
    val Green get() = Color(p.success)
    val Amber get() = Color(p.warning)
    val Red get() = Color(p.error)
    val Orange get() = Color(p.orange)
    val glow get() = Brush.linearGradient(listOf(Cyan, Primary))
    val bg get() = Brush.verticalGradient(listOf(Navy2, Navy))
}

private val type = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = 0.3.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 26.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.8.sp),
)

private fun scheme(p: Palette): ColorScheme {
    val c = { v: Long -> Color(v) }
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c(p.primary), onPrimary = c(p.onPrimary), primaryContainer = c(p.elevated), onPrimaryContainer = c(p.text),
        secondary = c(p.cyan), onSecondary = c(p.onPrimary), tertiary = c(p.purple), onTertiary = c(p.onPrimary),
        background = c(p.bg), onBackground = c(p.text), surface = c(p.card), onSurface = c(p.text),
        surfaceVariant = c(p.elevated), onSurfaceVariant = c(p.text2), outline = c(p.line), outlineVariant = c(p.line),
        error = c(p.error), onError = c(p.onPrimary),
        surfaceContainerLowest = c(p.bg), surfaceContainerLow = c(p.bg2), surfaceContainer = c(p.card),
        surfaceContainerHigh = c(p.elevated), surfaceContainerHighest = c(p.elevated), inverseSurface = c(p.text), inverseOnSurface = c(p.bg),
    )
}

@Composable
fun JarvisTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> isSystemInDarkTheme() }
    val target = if (dark) Palettes.Dark else Palettes.Light
    SideEffect { JX.p = target }
    val s = scheme(target)
    // Subtle cross-fade of the main surfaces when the theme changes.
    val bgAnim by animateColorAsState(s.background, tween(250), label = "bg")
    MaterialTheme(colorScheme = s.copy(background = bgAnim), typography = type, content = content)
}

/** WCAG 2.x relative-luminance contrast ratio; used by tests to keep every text/background pair readable. */
object Contrast {
    private fun ch(v: Int): Double { val c = v / 255.0; return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4) }
    fun luminance(argb: Long): Double = 0.2126 * ch(((argb shr 16) and 0xFF).toInt()) + 0.7152 * ch(((argb shr 8) and 0xFF).toInt()) + 0.0722 * ch((argb and 0xFF).toInt())
    fun ratio(a: Long, b: Long): Double { val la = luminance(a); val lb = luminance(b); return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05) }
}
