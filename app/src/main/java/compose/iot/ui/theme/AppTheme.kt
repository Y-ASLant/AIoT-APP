// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Appearance.kt, Accent.kt) — GPL-3.0
package compose.iot.ui.theme

import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import compose.iot.AiotApp
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.defaultTextStyles
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiContentColor
import top.yukonga.miuix.kmp.theme.darkColorScheme as miDark
import top.yukonga.miuix.kmp.theme.lightColorScheme as miLight

@Composable
internal fun AppTheme(content: @Composable () -> Unit) {
    val store = (LocalContext.current.applicationContext as AiotApp).preferencesManager.appearance
    val effects = Build.VERSION.SDK_INT >= 33 && LocalView.current.isHardwareAccelerated && isRuntimeShaderSupported()
    val vm = remember(store.value, effects) { store.value.forDevice(Build.VERSION.SDK_INT >= 31, effects) }
    val update: (Appearance) -> Unit = remember(store, effects) { { store.change(it, effects) } }
    val ctx = LocalContext.current
    val system = LocalConfiguration.current
    val dark =
        when (vm.mode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
    val originalDensity = LocalDensity.current
    val percent = vm.scale
    val scaled =
        remember(originalDensity, percent) {
            Density(originalDensity.density * percent / 100f, originalDensity.fontScale)
        }
    val localConfig =
        remember(system, dark, percent) {
            Configuration(system).apply {
                screenWidthDp = system.screenWidthDp * 100 / percent
                screenHeightDp = system.screenHeightDp * 100 / percent
                smallestScreenWidthDp = system.smallestScreenWidthDp * 100 / percent

                uiMode =
                    (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (dark) {
                        Configuration.UI_MODE_NIGHT_YES
                    } else {
                        Configuration.UI_MODE_NIGHT_NO
                    }
            }
        }
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(window, view, dark) {
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        onDispose {}
    }
    val mi = vm.miuix
    val monet = vm.monet
    val systemBase =
        remember(ctx, dark, monet, system) {
            when {
                monet && Build.VERSION.SDK_INT >= 31 -> {
                    if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                }

                dark -> {
                    darkColorScheme(
                        primary = Color(0xffC1C2FF),
                        onPrimary = Color(0xff21275C),
                        primaryContainer = Color(0xff383F76),
                        onPrimaryContainer = Color(0xffE1E1FF),
                        secondaryContainer = Color(0xff384056),
                        onSecondaryContainer = Color(0xffDFE5FF),
                    )
                }

                else -> {
                    lightColorScheme(
                        primary = Color(0xff4B55A5),
                        onPrimary = Color.White,
                        primaryContainer = Color(0xffDFE1FF),
                        onPrimaryContainer = Color(0xff141C54),
                        secondaryContainer = Color(0xffE0E6FA),
                        onSecondaryContainer = Color(0xff26304C),
                    )
                }
            }
        }
    val hue = if (monet) vm.hue else -1
    val base = remember(systemBase, hue, dark) { systemBase.withAccent(hue, dark) }
    val palette =
        remember(base, mi, monet, dark) {
            if (!mi) {
                if (dark) base.copy(onSurface = Color.White, onBackground = Color.White) else base
            } else {
                val accent =
                    if (monet) {
                        base.primary
                    } else if (dark) {
                        Color(0xFF72AAFF)
                    } else {
                        Color(0xFF3478F6)
                    }
                val bg = if (dark) Color(0xFF000000) else Color(0xFFF6F6F8)
                val card = if (dark) Color(0xFF1C1C1E) else Color.White
                val inset = if (dark) Color(0xFF303033) else Color(0xFFF1F2F4)
                val ink = if (dark) Color.White else Color(0xFF171719)
                val muted = if (dark) Color(0xFFC2C3CA) else Color(0xFF696B71)
                val soft = lerp(card, accent, if (dark) .19f else .10f)
                base.copy(
                    primary = accent,
                    onPrimary =
                        if (monet) {
                            base.onPrimary
                        } else if (dark) {
                            Color(0xFF071F40)
                        } else {
                            Color.White
                        },
                    primaryContainer = soft,
                    onPrimaryContainer = accent,
                    secondary = accent,
                    secondaryContainer = soft,
                    onSecondaryContainer = accent,
                    tertiary = if (monet) base.tertiary else accent,
                    tertiaryContainer = soft,
                    onTertiaryContainer = accent,
                    background = bg,
                    onBackground = ink,
                    surface = bg,
                    onSurface = ink,
                    onSurfaceVariant = muted,
                    surfaceVariant = inset,
                    surfaceContainer = card,
                    surfaceContainerLow = card,
                    surfaceContainerHigh = card,
                    surfaceContainerHighest = inset,
                    surfaceContainerLowest = card,
                    outlineVariant = ink.copy(alpha = .12f),
                    surfaceTint = Color.Transparent,
                )
            }
        }
    val miColors =
        remember(dark, palette) {
            (if (dark) miDark() else miLight()).copy(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryVariant = palette.primary,
                primaryContainer = palette.primary,
                onPrimaryContainer = palette.onPrimary,
                tertiaryContainer = palette.primaryContainer,
                onTertiaryContainer = palette.primary,
                surface = palette.surface,
                onSurface = palette.onSurface,
                surfaceContainer = palette.surfaceContainer,
                onSurfaceContainer = palette.onSurface,
                onSecondaryVariant = palette.onSurface,
                secondaryVariant = palette.surfaceContainerHighest,
                secondaryContainer = palette.surfaceContainerHighest,
                onSecondaryContainer = palette.onSurfaceVariant,
                secondaryContainerVariant = palette.surfaceContainerHighest,
                onSecondaryContainerVariant = palette.onSurfaceVariant,
                surfaceContainerHigh = palette.surfaceContainerHigh,
                surfaceContainerHighest = palette.surfaceContainerHighest,
                onSurfaceContainerHighest = palette.onSurface,
                background = palette.surfaceContainer,
                onBackground = palette.onSurface,
                disabledPrimaryButton = lerp(palette.surfaceContainer, palette.primary, .28f),
                disabledOnPrimaryButton = palette.onSurface.copy(alpha = .45f),
                error = palette.error,
                surfaceVariant = palette.surfaceContainer,
                sliderBackground = palette.surfaceContainerHighest,
                onBackgroundVariant = palette.onSurfaceVariant,
                onSurfaceVariantSummary = palette.onSurfaceVariant,
                onSurfaceVariantActions = palette.onSurfaceVariant,
                dividerLine = palette.outlineVariant,
            )
        }
    MaterialExpressiveTheme(
        colorScheme = palette,
        motionScheme = if (mi) MotionScheme.standard() else MotionScheme.expressive(),
    ) {
        CompositionLocalProvider(
            LocalConfiguration provides localConfig,
            LocalDensity provides scaled,
            LocalAppearance provides vm,
            LocalAppearanceChange provides update,
            LocalEffectsSupported provides effects,
            LocalSystemAccent provides systemBase.primary,
        ) {
            val indication = LocalIndication.current
            val overscroll = LocalOverscrollFactory.current
            val type = MaterialTheme.typography
            val styles = remember(type, mi) { if (mi) defaultTextStyles() else type.appTextStyles() }
            MiuixTheme(colors = miColors, textStyles = styles) {
                CompositionLocalProvider(
                    LocalContentColor provides palette.onSurface,
                    MiContentColor provides palette.onSurface,
                    LocalIndication provides if (mi) LocalIndication.current else indication,
                    LocalOverscrollFactory provides
                        if (mi) LocalOverscrollFactory.current else overscroll,
                    content = content,
                )
            }
        }
    }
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

private fun ColorScheme.withAccent(
    hue: Int,
    dark: Boolean,
): ColorScheme {
    if (hue !in 0..359) return this

    fun tone(
        offset: Int,
        sat: Float,
        l: Float,
        d: Float,
    ) = Color.hsl(((hue + offset) % 360).toFloat(), sat, if (dark) d else l)
    return copy(
        primary = accentColor(hue, dark),
        onPrimary = if (dark) tone(0, .74f, 1f, .16f) else Color.White,
        primaryContainer = tone(0, .80f, .91f, .25f),
        onPrimaryContainer = tone(0, .74f, .16f, .92f),
        secondary = tone(0, .29f, .34f, .78f),
        onSecondary = tone(0, .26f, 1f, .16f),
        secondaryContainer = tone(0, .38f, .91f, .24f),
        onSecondaryContainer = tone(0, .35f, .16f, .93f),
        tertiary = accentColor((hue + 48) % 360, dark),
        onTertiary = tone(48, .62f, 1f, .14f),
        tertiaryContainer = tone(48, .6f, .91f, .23f),
        onTertiaryContainer = tone(48, .55f, .15f, .92f),
        surfaceTint = accentColor(hue, dark),
        inversePrimary = accentColor(hue, !dark),
    )
}

private fun Typography.appTextStyles() =
    defaultTextStyles(
        main = bodyLarge,
        paragraph = bodyLarge,
        body1 = bodyLarge,
        body2 = bodyMedium,
        button = labelLarge,
        footnote1 = bodySmall,
        footnote2 = labelSmall,
        headline1 = titleMedium,
        headline2 = titleMedium,
        subtitle = titleSmall,
        title1 = headlineLarge,
        title2 = headlineMedium,
        title3 = titleLarge,
        title4 = titleMedium,
    )
