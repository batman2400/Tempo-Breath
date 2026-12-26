package lk.fade.tempobreath.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object TempoColors {
    val LightBackground = Color(0xFFF5F8FA)
    val LightSurface = Color(0xFFFFFFFF)
    val LightPrimaryText = Color(0xFF112B38)
    val LightSecondaryText = Color(0xFF435D69)
    val LightInhale = Color(0xFF006B63)
    val LightExhale = Color(0xFF2452A0)
    val LightAttention = Color(0xFF805000)
    val LightDestructive = Color(0xFFA51D32)

    val DarkBackground = Color(0xFF0B1924)
    val DarkSurface = Color(0xFF142A38)
    val DarkPrimaryText = Color(0xFFF3FAFC)
    val DarkSecondaryText = Color(0xFFB6CED8)
    val DarkInhale = Color(0xFF61E6CF)
    val DarkExhale = Color(0xFF91BCFF)
    val DarkAttention = Color(0xFFFFD380)
    val DarkDestructive = Color(0xFFFFABB4)
}

private val LightColorScheme = lightColorScheme(
    primary = TempoColors.LightInhale,
    onPrimary = Color.White,
    secondary = TempoColors.LightExhale,
    onSecondary = Color.White,
    tertiary = TempoColors.LightAttention,
    onTertiary = Color.White,
    background = TempoColors.LightBackground,
    onBackground = TempoColors.LightPrimaryText,
    surface = TempoColors.LightSurface,
    onSurface = TempoColors.LightPrimaryText,
    onSurfaceVariant = TempoColors.LightSecondaryText,
    error = TempoColors.LightDestructive,
    onError = Color.White,
)

private val DarkColorScheme = darkColorScheme(
    primary = TempoColors.DarkInhale,
    onPrimary = TempoColors.DarkBackground,
    secondary = TempoColors.DarkExhale,
    onSecondary = TempoColors.DarkBackground,
    tertiary = TempoColors.DarkAttention,
    onTertiary = TempoColors.DarkBackground,
    background = TempoColors.DarkBackground,
    onBackground = TempoColors.DarkPrimaryText,
    surface = TempoColors.DarkSurface,
    onSurface = TempoColors.DarkPrimaryText,
    onSurfaceVariant = TempoColors.DarkSecondaryText,
    error = TempoColors.DarkDestructive,
    onError = TempoColors.DarkBackground,
)

/** Typography scale matching ui-ux.md (Phase 40sp bold, Cadence 32sp, Title 24sp, Body 16sp, Supporting 14sp). */
private val TempoTypography = Typography(
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 46.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
)

@Composable
fun TempoBreathTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TempoTypography,
        content = content,
    )
}
