package com.ledger.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val PositiveGreen = Color(0xFF1B5E20)
val NegativeRed = Color(0xFFB71C1C)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF1B5E20),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6C9),
    onPrimaryContainer = Color(0xFF002204),
    secondary = Color(0xFF386663),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFBCECE8),
    onSecondaryContainer = Color(0xFF00201E),
    background = Color(0xFFF7F9F6),
    surface = Color.White,
    surfaceVariant = Color(0xFFEBEFEA)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF00390B),
    primaryContainer = Color(0xFF005315),
    onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Color(0xFFA0D0CC),
    onSecondary = Color(0xFF003734)
)

@Composable
fun LedgerTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content
    )
}
