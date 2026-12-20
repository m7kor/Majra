package com.majra.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.majra.app.R

@Immutable
data class MajraPalette(
    val isDark: Boolean,
    val bg: Color,
    val bg2: Color,
    val surface: Color,
    val surface2: Color,
    val surfaceHigh: Color,
    val line: Color,
    val line2: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val accent: Color,
    val accentH: Color,
    val accentDim: Color,
    val accentText: Color,
    val ok: Color,
    val okBg: Color,
    val okText: Color,
    val warn: Color
)

val MajraDarkPalette = MajraPalette(
    isDark = true,
    bg = Color(0xFF111114),           // dark-surface
    bg2 = Color(0xFF0D0D10),          // dark-surface-container-lowest
    surface = Color(0xFF18181C),      // dark-surface-container-low
    surface2 = Color(0xFF1E1E24),     // dark-surface-container
    surfaceHigh = Color(0xFF27272F),  // dark-surface-container-high
    line = Color(0xFF2E2E38),         // dark-outline-variant
    line2 = Color(0xFF3F3F4C),        // elevated outline
    text = Color(0xFFF4F4F6),         // dark-on-surface
    text2 = Color(0xFFA1A1AA),        // dark-on-surface-variant
    text3 = Color(0xFF71717A),        // dark-outline
    accent = Color(0xFFE11D48),       // brand-crimson / dark-primary-container
    accentH = Color(0xFFF43F5E),      // hover / pressed crimson
    accentDim = Color(0x24E11D48),    // soft crimson tint
    accentText = Color(0xFFFFB3B6),   // dark-primary
    ok = Color(0xFF10B981),           // status-ready
    okBg = Color(0xFF064E3B),         // dark-tertiary-container
    okText = Color(0xFFA7F3D0),       // dark-on-tertiary-container
    warn = Color(0xFFF59E0B)          // status-warning
)

val MajraLightPalette = MajraPalette(
    isDark = false,
    bg = Color(0xFFFAFAFA),           // light-surface
    bg2 = Color(0xFFFFFFFF),          // light-surface-container-lowest
    surface = Color(0xFFF4F4F6),      // light-surface-container-low
    surface2 = Color(0xFFECECEF),     // light-surface-container
    surfaceHigh = Color(0xFFE4E4E7),  // light-surface-container-high
    line = Color(0xFFD4D4D8),         // light-outline-variant
    line2 = Color(0xFFB4B4BC),        // elevated outline
    text = Color(0xFF18181B),         // light-on-surface
    text2 = Color(0xFF52525B),        // light-on-surface-variant
    text3 = Color(0xFF71717A),        // light-outline
    accent = Color(0xFFE11D48),       // brand-crimson / light-primary-container
    accentH = Color(0xFFB80035),      // light-primary
    accentDim = Color(0x1AE11D48),    // soft crimson tint
    accentText = Color(0xFFB80035),   // light-primary
    ok = Color(0xFF10B981),           // status-ready
    okBg = Color(0xFFD1FAE5),         // light-tertiary-container
    okText = Color(0xFF00382D),       // light-on-tertiary-container
    warn = Color(0xFFF59E0B)          // status-warning
)

val MajraArabicFontFamily = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_bold, FontWeight.Bold),
    Font(R.font.ibm_plex_sans_arabic_bold, FontWeight.ExtraBold)
)

val MajraMonoFontFamily = FontFamily(
    Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_mono_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_mono_semibold, FontWeight.Bold)
)

private val BaseTypography = Typography()

val MajraTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = MajraArabicFontFamily),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = MajraArabicFontFamily),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = MajraArabicFontFamily),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = MajraArabicFontFamily),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = MajraArabicFontFamily),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = MajraArabicFontFamily),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = MajraArabicFontFamily),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = MajraArabicFontFamily),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = MajraArabicFontFamily),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = MajraArabicFontFamily),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = MajraArabicFontFamily),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = MajraArabicFontFamily),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = MajraArabicFontFamily),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = MajraArabicFontFamily),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = MajraArabicFontFamily)
)

val LocalMajraPalette = staticCompositionLocalOf { MajraDarkPalette }
val LocalMajraIsEnglish = staticCompositionLocalOf { false }

object MajraTheme {
    val palette: MajraPalette
        @Composable get() = LocalMajraPalette.current

    val isEnglish: Boolean
        @Composable get() = LocalMajraIsEnglish.current

    val monoFamily: FontFamily = MajraMonoFontFamily
    val sansFamily: FontFamily = MajraArabicFontFamily

    val monoStyle: TextStyle
        get() = TextStyle(
            fontFamily = monoFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.5.sp
        )
}

@Composable
fun MajraThemeRoot(
    darkTheme: Boolean = true,
    isEnglish: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) MajraDarkPalette else MajraLightPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surface2,
            onSurfaceVariant = palette.text2,
            outline = palette.line,
            outlineVariant = palette.line2,
            error = palette.accent
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surface2,
            onSurfaceVariant = palette.text2,
            outline = palette.line,
            outlineVariant = palette.line2,
            error = palette.accent
        )
    }

    CompositionLocalProvider(
        LocalMajraPalette provides palette,
        LocalMajraIsEnglish provides isEnglish,
        LocalLayoutDirection provides if (isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MajraTypography,
            content = content
        )
    }
}
