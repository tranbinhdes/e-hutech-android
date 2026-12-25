package vn.ehutech.pro.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

object HutechColors {
    // Brand: HUTECH Cobalt Royal & Academic Gold Amber
    val CobaltLight = Color(0xFF0057D9)
    val CobaltDark = Color(0xFF4C8DFF)
    val CobaltDeep = Color(0xFF0A3A8A)
    val GoldLight = Color(0xFFD9820B)
    val GoldDark = Color(0xFFFFB74D)

    // Semantic
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Crimson = Color(0xFFEF4444)
    val Sky = Color(0xFF0EA5E9)

    // Dark Surfaces (Obsidian Midnight)
    val DarkBg = Color(0xFF0B0F17)
    val DarkSurface = Color(0xFF131A27)
    val DarkSurfaceVariant = Color(0xFF1A2334)
    val DarkBorder = Color(0xFF243047)
    val DarkText = Color(0xFFF1F5F9)
    val DarkMuted = Color(0xFF94A3B8)

    // Light Surfaces (Warm Porcelain)
    val LightBg = Color(0xFFF4F7FC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFEBF0F9)
    val LightBorder = Color(0xFFDDE5F2)
    val LightText = Color(0xFF0F172A)
    val LightMuted = Color(0xFF52627A)
}

private val DarkColors = darkColorScheme(
    primary = HutechColors.CobaltDark,
    onPrimary = Color(0xFF06152E),
    primaryContainer = Color(0xFF132D5E),
    onPrimaryContainer = Color(0xFFD9E6FF),
    secondary = HutechColors.GoldDark,
    onSecondary = Color(0xFF2D1900),
    secondaryContainer = Color(0xFF3E2908),
    onSecondaryContainer = Color(0xFFFFE0B2),
    tertiary = HutechColors.Emerald,
    background = HutechColors.DarkBg,
    onBackground = HutechColors.DarkText,
    surface = HutechColors.DarkSurface,
    onSurface = HutechColors.DarkText,
    surfaceVariant = HutechColors.DarkSurfaceVariant,
    onSurfaceVariant = HutechColors.DarkMuted,
    outline = HutechColors.DarkBorder,
    outlineVariant = HutechColors.DarkBorder,
    error = HutechColors.Crimson,
)

private val LightColors = lightColorScheme(
    primary = HutechColors.CobaltLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FF),
    onPrimaryContainer = Color(0xFF002460),
    secondary = HutechColors.GoldLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEACC),
    onSecondaryContainer = Color(0xFF4A2800),
    tertiary = HutechColors.Emerald,
    background = HutechColors.LightBg,
    onBackground = HutechColors.LightText,
    surface = HutechColors.LightSurface,
    onSurface = HutechColors.LightText,
    surfaceVariant = HutechColors.LightSurfaceVariant,
    onSurfaceVariant = HutechColors.LightMuted,
    outline = HutechColors.LightBorder,
    outlineVariant = HutechColors.LightBorder,
    error = HutechColors.Crimson,
)

private val HutechTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 19.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
)


object HutechRadius {
    val NavPill = RoundedCornerShape(28.dp)
    val SheetTop = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val Hero = RoundedCornerShape(22.dp)
    val Card = RoundedCornerShape(18.dp)
    val Tile = RoundedCornerShape(16.dp)
    val Control = RoundedCornerShape(12.dp)
    val Compact = RoundedCornerShape(10.dp)
    val Micro = RoundedCornerShape(8.dp)
    val Pill = RoundedCornerShape(999.dp)
}

private val HutechShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = HutechRadius.Compact,
    medium = HutechRadius.Control,
    large = HutechRadius.Card,
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun EHutechProTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val barColor = if (darkTheme) HutechColors.DarkBg.toArgb() else HutechColors.LightBg.toArgb()
            @Suppress("DEPRECATION")
            run {
                window.statusBarColor = barColor
                window.navigationBarColor = barColor
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = HutechTypography,
        shapes = HutechShapes,
        content = content,
    )
}
