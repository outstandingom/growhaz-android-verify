package com.growhaz.verify.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val GhIceBg = Color(0xFFD8E2EB)
val GhSurface = Color(0xFFFFFFFF)
val GhSoftIce = Color(0xFFF4F7FA)
val GhNavy = Color(0xFF134371)
val GhNavyDark = Color(0xFF0D2F52)
val GhPink = Color(0xFFDB0D75)
val GhPinkHover = Color(0xFFB80A62)
val GhBody = Color(0xFF2B4563)
val GhMuted = Color(0xFF546E8A)
val GhBorder = Color(0x26134371)
val GhEmerald = Color(0xFF10B981)
val GhEmeraldBg = Color(0xFFECFDF5)
val GhAmber = Color(0xFFF59E0B)
val GhAmberBg = Color(0xFFFFFBEB)
val GhRed = Color(0xFFDC2626)
val GhRedBg = Color(0xFFFEF2F2)

private val GrowHazColorScheme = lightColorScheme(
    primary = GhPink,
    onPrimary = Color.White,
    secondary = GhNavy,
    onSecondary = Color.White,
    background = GhIceBg,
    onBackground = GhNavy,
    surface = GhSurface,
    onSurface = GhNavy,
    surfaceVariant = GhSoftIce,
    onSurfaceVariant = GhBody,
    outline = GhBorder,
    error = GhRed,
)

@Composable
fun GrowHazTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GrowHazColorScheme,
        content = content,
    )
}
