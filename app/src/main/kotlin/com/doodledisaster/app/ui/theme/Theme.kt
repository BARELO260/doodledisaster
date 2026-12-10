package com.doodledisaster.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Paleta del juego. Cambia aquí los colores y se actualiza toda la app. */
object DD {
    val Ink = Color(0xFF1B1B2F)
    val Paper = Color(0xFFFFF8E7)
    val Tomato = Color(0xFFE63946)
    val Orange = Color(0xFFFF8A00)
    val Sun = Color(0xFFFFD23F)
    val Mint = Color(0xFF2EC4B6)
    val Sky = Color(0xFF3A86FF)
    val Grape = Color(0xFF8338EC)
    val Pink = Color(0xFFFF5DA2)
    val Disabled = Color(0xFFC9C3B3)
}

/**
 * TIPOGRAFÍAS: para usar las tuyas, pon los .ttf en res/font/ (minúsculas, sin espacios) y reemplaza por
 *   val DisplayFont = FontFamily(Font(R.font.mi_titulo, FontWeight.Bold))
 * Todo el juego usa estas dos familias.
 */
val DisplayFont: FontFamily = FontFamily.Default
val BodyFont: FontFamily = FontFamily.Default

private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp, lineHeight = 48.sp),
    headlineMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 34.sp),
    titleLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp),
    bodyLarge = TextStyle(fontFamily = BodyFont, fontSize = 18.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = BodyFont, fontSize = 16.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp),
)

@Composable
fun DoodleTheme(content: @Composable () -> Unit) {
    // El estilo cartoon es siempre claro (papel + tinta); no se adapta al modo oscuro del sistema.
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = DD.Tomato, onPrimary = Color.White, secondary = DD.Mint, tertiary = DD.Sun,
            background = DD.Paper, onBackground = DD.Ink, surface = Color.White, onSurface = DD.Ink,
        ),
        typography = AppTypography,
        content = content,
    )
}
