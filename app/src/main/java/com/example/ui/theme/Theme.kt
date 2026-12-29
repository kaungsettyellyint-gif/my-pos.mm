package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightPosColorScheme = lightColorScheme(
    primary = NavyDeep,
    onPrimary = CrispWhite,
    primaryContainer = NavyContainer,
    onPrimaryContainer = GoldSoft,
    secondary = GoldPrimary,
    onSecondary = CrispWhite,
    secondaryContainer = GoldSoft,
    onSecondaryContainer = GoldOnDark,
    tertiary = GoldBright,
    onTertiary = NavyDeep,
    background = AlabasterBg,
    onBackground = TextPrimaryLight,
    surface = CrispWhite,
    onSurface = TextPrimaryLight,
    surfaceVariant = WarmSand,
    onSurfaceVariant = TextSecondaryLight,
    outline = SlateBorderLight,
    outlineVariant = Color(0xFFEDF0F5),
    error = CrimsonOut,
    onError = CrispWhite,
    errorContainer = CrimsonBgLight,
    onErrorContainer = CrimsonOut
)

private val DarkPosColorScheme = darkColorScheme(
    primary = GoldBright,
    onPrimary = NavyDeep,
    primaryContainer = GoldContainerDark,
    onPrimaryContainer = GoldSoft,
    secondary = GoldPrimary,
    onSecondary = NavyDeep,
    secondaryContainer = NavyContainer,
    onSecondaryContainer = GoldSoft,
    tertiary = GoldSoft,
    onTertiary = NavyDeep,
    background = NavyDeep,
    onBackground = TextPrimaryDark,
    surface = NavySurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = NavyContainer,
    onSurfaceVariant = TextSecondaryDark,
    outline = SlateBorderDark,
    outlineVariant = Color(0xFF1B2B44),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = CrimsonBgDark,
    onErrorContainer = Color(0xFFFECACA)
)

data class PosSemanticColors(
    val okText: Color,
    val okBg: Color,
    val lowText: Color,
    val lowBg: Color,
    val outText: Color,
    val outBg: Color,
    val goldAccent: Color,
    val navySurface: Color
)

val LocalPosColors = staticCompositionLocalOf {
    PosSemanticColors(
        okText = EmeraldOk,
        okBg = EmeraldBgLight,
        lowText = AmberLow,
        lowBg = AmberBgLight,
        outText = CrimsonOut,
        outBg = CrimsonBgLight,
        goldAccent = GoldPrimary,
        navySurface = NavyDeep
    )
}

private val PosShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MyPosTheme(
    darkTheme: Boolean = false,
    isMyanmar: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkPosColorScheme else LightPosColorScheme
    val semanticColors = if (darkTheme) {
        PosSemanticColors(
            okText = Color(0xFF4ADE80),
            okBg = EmeraldBgDark,
            lowText = Color(0xFFFBBF24),
            lowBg = AmberBgDark,
            outText = Color(0xFFF87171),
            outBg = CrimsonBgDark,
            goldAccent = GoldBright,
            navySurface = NavySurface
        )
    } else {
        PosSemanticColors(
            okText = EmeraldOk,
            okBg = EmeraldBgLight,
            lowText = AmberLow,
            lowBg = AmberBgLight,
            outText = CrimsonOut,
            outBg = CrimsonBgLight,
            goldAccent = GoldPrimary,
            navySurface = NavyDeep
        )
    }

    CompositionLocalProvider(LocalPosColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildPosTypography(isMyanmar = isMyanmar),
            shapes = PosShapes,
            content = content
        )
    }
}
