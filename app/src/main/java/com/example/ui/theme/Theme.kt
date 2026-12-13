package com.example.ui.theme

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import java.util.Locale

private val PassAnderDarkColorScheme = darkColorScheme(
    primary = EmeraldCore,
    onPrimary = Color(0xFF021A12),
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldNeon,
    secondary = VioletCore,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = VioletContainerDark,
    onSecondaryContainer = VioletGlow,
    tertiary = EmeraldNeon,
    background = ObsidianVoid,
    onBackground = TextPrimaryDark,
    surface = ObsidianGraphite,
    onSurface = TextPrimaryDark,
    surfaceVariant = MetallicSlate,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainer = MetallicSlate,
    surfaceContainerHigh = MetallicElevated,
    outline = MetallicBorder,
    outlineVariant = MetallicHighlight,
    error = CrimsonDanger,
    onError = Color.White,
    errorContainer = CrimsonDarkContainer
)

private val PassAnderLightColorScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = VioletDeep,
    onSecondary = Color.White,
    secondaryContainer = VioletContainerLight,
    onSecondaryContainer = Color(0xFF4C1D95),
    tertiary = EmeraldCore,
    background = TitaniumCanvas,
    onBackground = TextPrimaryLight,
    surface = TitaniumSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = TitaniumElevated,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainer = TitaniumSurface,
    surfaceContainerHigh = TitaniumElevated,
    outline = TitaniumBorder,
    error = CrimsonDanger,
    onError = Color.White
)

private val PassAnderShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Immutable
data class PassAnderExtendedColors(
    val glassSurface: Color,
    val glassBorder: Color,
    val metallicTop: Color,
    val metallicBottom: Color,
    val neonEmeraldGlow: Color,
    val neonVioletGlow: Color,
    val warningAmber: Color,
    val isDark: Boolean
)

val LocalPassAnderColors = staticCompositionLocalOf {
    PassAnderExtendedColors(
        glassSurface = Color(0xCC141A23),
        glassBorder = Color(0x5539485E),
        metallicTop = Color(0xFF1A222E),
        metallicBottom = Color(0xFF0E131B),
        neonEmeraldGlow = Color(0x4410B981),
        neonVioletGlow = Color(0x448B5CF6),
        warningAmber = AmberWarning,
        isDark = true
    )
}

@Composable
fun PassAnderTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    language: AppLanguage = AppLanguage.ENGLISH,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (isDark) PassAnderDarkColorScheme else PassAnderLightColorScheme
    val extended = if (isDark) {
        PassAnderExtendedColors(
            glassSurface = Color(0xCC131922),
            glassBorder = Color(0x663A495E),
            metallicTop = Color(0xFF1A2330),
            metallicBottom = Color(0xFF0D1219),
            neonEmeraldGlow = Color(0x3D10B981),
            neonVioletGlow = Color(0x3D8B5CF6),
            warningAmber = AmberWarning,
            isDark = true
        )
    } else {
        PassAnderExtendedColors(
            glassSurface = Color(0xE6FFFFFF),
            glassBorder = Color(0xFFC5D3E3),
            metallicTop = Color(0xFFFFFFFF),
            metallicBottom = Color(0xFFEDF2F8),
            neonEmeraldGlow = Color(0x28059669),
            neonVioletGlow = Color(0x286D28D9),
            warningAmber = AmberWarning,
            isDark = false
        )
    }

    val layoutDirection = if (language == AppLanguage.PERSIAN) LayoutDirection.Rtl else LayoutDirection.Ltr
    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, language) {
        val locale = Locale.forLanguageTag(language.code)
        val config = Configuration(baseContext.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        baseContext.createConfigurationContext(config)
    }

    CompositionLocalProvider(
        LocalPassAnderColors provides extended,
        LocalLayoutDirection provides layoutDirection,
        LocalContext provides localizedContext
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = passAnderTypography(language),
            shapes = PassAnderShapes,
            content = content
        )
    }
}
