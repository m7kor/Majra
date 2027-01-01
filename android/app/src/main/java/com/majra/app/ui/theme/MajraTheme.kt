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
    val accent2: Color,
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
    bg = Color(0xFF09090D),           // obsidian canvas
    bg2 = Color(0xFF0E0E15),          // deepest layer
    surface = Color(0xFF14141D),      // card surface
    surface2 = Color(0xFF1D1D29),     // elevated surface
    surfaceHigh = Color(0xFF282838),  // highlight surface
    line = Color(0xFF262633),         // hairline
    line2 = Color(0xFF3A3A4E),        // strong hairline
    text = Color(0xFFF5F5F8),
    text2 = Color(0xFFA7A7B7),
    text3 = Color(0xFF707083),
    accent = Color(0xFFFF4D6D),       // aurora coral
    accent2 = Color(0xFFFFB454),      // warm amber companion
    accentH = Color(0xFFFF7A59),
    accentDim = Color(0x24FF4D6D),
    accentText = Color(0xFFFFB3C0),
    ok = Color(0xFF2EE6A6),
    okBg = Color(0xFF083D31),
    okText = Color(0xFFA7F7DF),
    warn = Color(0xFFFFC857)
)

val MajraLightPalette = MajraPalette(
    isDark = false,
    bg = Color(0xFFF4F1EC),           // warm paper
    bg2 = Color(0xFFFBF9F6),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF7F4EF),
    surfaceHigh = Color(0xFFEDE8E1),
    line = Color(0xFFE2DCD4),
    line2 = Color(0xFFC9C0B6),
    text = Color(0xFF1B1714),
    text2 = Color(0xFF5C544C),
    text3 = Color(0xFF8A8178),
    accent = Color(0xFFE11D48),
    accent2 = Color(0xFFF59E0B),
    accentH = Color(0xFFBE123C),
    accentDim = Color(0x1AE11D48),
    accentText = Color(0xFFBE123C),
    ok = Color(0xFF059669),
    okBg = Color(0xFFD1FAE5),
    okText = Color(0xFF00382D),
    warn = Color(0xFFD97706)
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
            secondary = palette.accent2,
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
            secondary = palette.accent2,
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
