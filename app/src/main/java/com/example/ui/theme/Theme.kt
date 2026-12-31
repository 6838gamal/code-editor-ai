package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val IdeDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnCyan,
    primaryContainer = CyanMuted,
    onPrimaryContainer = CyanBright,
    secondary = ElectricMint,
    onSecondary = OnMint,
    secondaryContainer = MintMuted,
    onSecondaryContainer = DiffAddText,
    tertiary = WarmAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = AmberMuted,
    onTertiaryContainer = WarmAmber,
    error = CoralRed,
    onError = OnRed,
    errorContainer = RedMuted,
    onErrorContainer = DiffRemoveText,
    background = ObsidianBg,
    onBackground = InkPrimary,
    surface = DeepNavySurface,
    onSurface = InkPrimary,
    surfaceVariant = CardSlate,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = CodeBg,
    surfaceContainerLow = DeepNavySurface,
    surfaceContainer = CardSlate,
    surfaceContainerHigh = ElevatedSlate,
    surfaceContainerHighest = HighestSlate,
    outline = HairlineBorder,
    outlineVariant = SubtleBorder
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun CodeEditorAITheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = IdeDarkColorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
