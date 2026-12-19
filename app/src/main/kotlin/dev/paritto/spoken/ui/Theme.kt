package dev.paritto.spoken.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

// 日本語の UI 向け。本文は16sp・行間約1.7、補助も13sp以上にする。
private val base = Typography()
private val SpokenTypography = base.copy(
    bodyLarge = base.bodyLarge.jp(16, 27),
    bodyMedium = base.bodyMedium.jp(16, 27),
    bodySmall = base.bodySmall.jp(13, 22),
    labelLarge = base.labelLarge.jp(16, 24),
    labelMedium = base.labelMedium.jp(13, 22),
    labelSmall = base.labelSmall.jp(13, 22),
)

private fun TextStyle.jp(size: Int, line: Int) = copy(fontSize = size.sp, lineHeight = line.sp)

@Composable
fun SpokenTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = colors, typography = SpokenTypography, content = content)
}
