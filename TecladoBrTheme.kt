package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AmberContainerDark = Color(0xFF5C4100)
val AmberContainerLight = Color(0xFFFFF0C2)
val AmberWarning = Color(0xFF8A5A00)
val EmeraldContainerDark = Color(0xFF174B35)
val EmeraldContainerLight = Color(0xFFD9F2E3)
val EmeraldSuccess = Color(0xFF176B43)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1A6DF1),
    secondary = Color(0xFF52617A),
    background = Color(0xFFF7F8FC),
    surface = Color(0xFFFFFFFF)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DBBFF),
    secondary = Color(0xFFBEC8DC),
    background = Color(0xFF111318),
    surface = Color(0xFF191B20)
)

@Composable
fun TecladoBrTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content
    )
}
