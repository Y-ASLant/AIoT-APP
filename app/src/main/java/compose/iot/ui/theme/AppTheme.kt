// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Appearance.kt, Accent.kt) — GPL-3.0
package compose.iot.ui.theme

import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import compose.iot.AiotApp
import compose.iot.data.preferences.PreferencesManager
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.*

internal val LocalPreferences = staticCompositionLocalOf<PreferencesManager> { error("AppTheme is required") }

@Composable
internal fun AppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val preferences = (context.applicationContext as AiotApp).preferencesManager ?: return
    val store = preferences.appearance
    val view = LocalView.current
    val effects = Build.VERSION.SDK_INT >= 33 && view.isHardwareAccelerated && isRuntimeShaderSupported()
    val appearance = remember(store.value, effects) { store.value.forDevice(Build.VERSION.SDK_INT >= 31, effects) }
    val update: (Appearance) -> Unit = remember(store, effects) { { store.change(it, effects) } }
    val system = LocalConfiguration.current
    val dark =
        when (appearance.mode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
    val originalDensity = LocalDensity.current
    val percent = appearance.scale
    val scaled = remember(originalDensity, percent) { Density(originalDensity.density * percent / 100f, originalDensity.fontScale) }
    val localConfig =
        remember(system, dark, percent) {
            Configuration(system).apply {
                screenWidthDp = system.screenWidthDp * 100 / percent
                screenHeightDp = system.screenHeightDp * 100 / percent
                smallestScreenWidthDp = system.smallestScreenWidthDp * 100 / percent
                val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
            }
        }
    val window = LocalActivity.current?.window
    SideEffect {
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val brand = if (dark) Color(0xFF69DFCF) else Color(0xFF00766F)
    val systemAccent =
        remember(context, system, dark, appearance.monet) {
            if (appearance.monet && Build.VERSION.SDK_INT >= 31) {
                Color(context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600))
            } else {
                brand
            }
        }
    val colors =
        remember(dark, systemAccent, appearance.hue, appearance.monet) {
            val primary =
                when {
                    !appearance.monet -> brand
                    appearance.hue < 0 -> systemAccent
                    else -> accentColor(appearance.hue, dark)
                }
            panelColors(dark, primary)
        }
    CompositionLocalProvider(
        LocalConfiguration provides localConfig,
        LocalDensity provides scaled,
        LocalPreferences provides preferences,
        LocalAppearance provides appearance,
        LocalAppearanceChange provides update,
        LocalEffectsSupported provides effects,
        LocalSystemAccent provides systemAccent,
        LocalContentColor provides colors.onSurface,
    ) {
        MiuixTheme(colors = colors, textStyles = remember { panelTypography() }, content = content)
    }
}

private fun panelTypography() =
    defaultTextStyles(
        main = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
        title1 = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
        title2 = TextStyle(fontSize = 23.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold),
        title3 = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
        headline1 = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        headline2 = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
        button = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
        body2 = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        footnote1 = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    )

private fun panelColors(
    dark: Boolean,
    primary: Color,
): Colors {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val surface = if (dark) Color(0xFF0C1317) else Color(0xFFF2F5F6)
    val card = if (dark) Color(0xFF162126) else Color.White
    val inset = if (dark) Color(0xFF233238) else Color(0xFFEDF2F3)
    val ink = if (dark) Color(0xFFEAF2F4) else Color(0xFF122A32)
    val muted = if (dark) Color(0xFFADBDC3) else Color(0xFF536870)
    val subtle = if (dark) Color(0xFF8CA3AA) else Color(0xFF647C84)
    val line = if (dark) Color(0xFF314047) else Color(0xFFDFE7E9)
    val onPrimary = if (primary.luminance() > .18f) Color(0xFF071F23) else Color.White
    val soft = lerp(card, primary, if (dark) .16f else .095f)
    val disabled = lerp(inset, primary, .22f)
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryVariant = primary,
        onPrimaryVariant = soft,
        primaryContainer = primary,
        onPrimaryContainer = onPrimary,
        disabledPrimary = disabled,
        disabledPrimaryButton = disabled,
        disabledPrimarySlider = disabled,
        disabledOnPrimaryButton = muted,
        disabledOnPrimary = muted,
        secondary = line,
        secondaryVariant = inset,
        onSecondaryVariant = ink,
        secondaryContainer = inset,
        onSecondaryContainer = muted,
        secondaryContainerVariant = inset,
        onSecondaryContainerVariant = subtle,
        tertiaryContainer = soft,
        onTertiaryContainer = primary,
        tertiaryContainerVariant = soft,
        background = card,
        onBackground = ink,
        onBackgroundVariant = muted,
        surface = surface,
        onSurface = ink,
        surfaceVariant = card,
        onSurfaceSecondary = muted,
        onSurfaceVariantSummary = muted,
        onSurfaceVariantActions = subtle,
        surfaceContainer = card,
        onSurfaceContainer = ink,
        onSurfaceContainerVariant = muted,
        surfaceContainerHigh = inset,
        onSurfaceContainerHigh = muted,
        surfaceContainerHighest = inset,
        onSurfaceContainerHighest = ink,
        outline = line,
        dividerLine = line,
        sliderBackground = line,
        sliderKeyPoint = subtle,
        sliderKeyPointForeground = onPrimary,
    )
}

internal fun accentColor(
    hue: Int,
    dark: Boolean,
): Color {
    val h = hue.toFloat()
    if (dark) return Color.hsl(h, .82f, .78f)
    var low = .22f
    var high = .53f
    repeat(10) {
        val mid = (low + high) / 2
        if (Color.hsl(h, .72f, mid).luminance() > .14f) high = mid else low = mid
    }
    return Color.hsl(h, .72f, low)
}
