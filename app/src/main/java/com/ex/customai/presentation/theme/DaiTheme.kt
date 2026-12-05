package com.ex.customai.presentation.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DaiLightColors = lightColorScheme(
    primary = Color(0xFF5364D9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2E5FF),
    onPrimaryContainer = Color(0xFF111B58),
    secondary = Color(0xFF53616D),
    background = Color(0xFFF8F9FC),
    surface = Color(0xFFF8F9FC),
    surfaceVariant = Color(0xFFE9ECF3),
)

private val DaiDarkColors = darkColorScheme(
    primary = Color(0xFFB9C1FF),
    onPrimary = Color(0xFF202B80),
    primaryContainer = Color(0xFF3946A8),
    onPrimaryContainer = Color(0xFFE1E4FF),
    secondary = Color(0xFFBBC7D4),
    background = Color(0xFF101218),
    surface = Color(0xFF101218),
    surfaceVariant = Color(0xFF252832),
)

@Composable
fun DaiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && darkTheme ->
            dynamicDarkColorScheme(context)
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            dynamicLightColorScheme(context)
        darkTheme -> DaiDarkColors
        else -> DaiLightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
