package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

private val OvobrianLightColorScheme =
  lightColorScheme(
    primary = LightTextPrimary,
    onPrimary = LightMainBg,
    secondary = LightTextSecondary,
    onSecondary = LightMainBg,
    background = LightMainBg,
    onBackground = LightTextPrimary,
    surface = LightMainBg,
    onSurface = LightTextPrimary,
    surfaceVariant = LightUserBubbleBg,
    onSurfaceVariant = LightTextSecondary,
    outline = LightComposerBorder,
    outlineVariant = LightDivider,
    error = LightDanger,
  )

private val OvobrianDarkColorScheme =
  darkColorScheme(
    primary = DarkTextPrimary,
    onPrimary = DarkSidebarBg,
    secondary = DarkTextSecondary,
    onSecondary = DarkSidebarBg,
    background = DarkMainBg,
    onBackground = DarkTextPrimary,
    surface = DarkMainBg,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkElevatedSurface,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkComposerBorder,
    outlineVariant = DarkDivider,
    error = DarkDanger,
  )

private val OvobrianShapes =
  Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

val LocalOvobrianColors = staticCompositionLocalOf { LightOvobrianColors }

object OvobrianThemeTokens {
  val colors: OvobrianColors
    @Composable @ReadOnlyComposable get() = LocalOvobrianColors.current
}

@Composable
fun OvobrianTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val ovobrianColors = if (darkTheme) DarkOvobrianColors else LightOvobrianColors
  val materialColors = if (darkTheme) OvobrianDarkColorScheme else OvobrianLightColorScheme

  CompositionLocalProvider(LocalOvobrianColors provides ovobrianColors) {
    MaterialTheme(
      colorScheme = materialColors,
      typography = OvobrianTypography,
      shapes = OvobrianShapes,
      content = content,
    )
  }
}
