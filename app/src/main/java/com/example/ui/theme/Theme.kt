package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TaraDarkColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = Color(0xFF030712),
    primaryContainer = Color(0xFF0B243B),
    onPrimaryContainer = Color(0xFFE0F7FA),
    
    secondary = IndianSaffron,
    onSecondary = Color(0xFF1E0A00),
    secondaryContainer = Color(0xFF452206),
    onSecondaryContainer = Color(0xFFFFE0B2),
    
    tertiary = GoldenAura,
    onTertiary = Color(0xFF261900),
    
    background = DeepObsidianBackground,
    onBackground = TextPrimary,
    
    surface = MidnightSurface,
    onSurface = TextPrimary,
    
    surfaceVariant = CardSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    
    outline = BorderOutlineSubtle,
    outlineVariant = Color(0xFF1E293B)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false, // Always enforce premium cyber Indian aesthetic
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TaraDarkColorScheme,
        typography = Typography,
        content = content
    )
}
