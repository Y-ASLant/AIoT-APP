// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Dashboard.kt) — GPL-3.0
package compose.iot.ui.theme

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit

internal enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Immutable
internal data class Appearance(
    val miuix: Boolean = true,
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val monet: Boolean = false,
    val hue: Int = -1,
    val floating: Boolean = true,
    val blur: Boolean = false,
    val glass: Boolean = false,
    val predictiveBack: Boolean = false,
    val scale: Int = 100,
) {
    fun forDevice(
        dynamicColor: Boolean,
        effects: Boolean,
    ): Appearance =
        copy(
            monet = monet && dynamicColor,
            hue = hue.takeIf { it in -1..359 } ?: -1,
            scale = scale.coerceIn(85, 120),
            blur = blur && effects,
            glass = glass && floating && blur && effects,
        )

    // Enabling glass turns on both dependencies. Turning either off must not re-enable it.
    fun changeTo(
        request: Appearance,
        dynamicColor: Boolean,
        effects: Boolean,
    ): Appearance {
        val next = if (!glass && request.glass && effects) request.copy(blur = true, floating = true) else request
        return next.forDevice(dynamicColor, effects)
    }
}

internal val LocalAppearance = compositionLocalOf { Appearance() }
internal val LocalAppearanceChange = staticCompositionLocalOf<(Appearance) -> Unit> { error("AppTheme is required") }
internal val LocalEffectsSupported = staticCompositionLocalOf { false }
internal val LocalSystemAccent = compositionLocalOf { Color.Unspecified }

internal class AppearanceStore(
    private val prefs: SharedPreferences,
) {
    private val dynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var value by mutableStateOf(
        Appearance(
            miuix = prefs.getBoolean("miuix", true),
            mode = ThemeMode.entries.getOrNull(prefs.getInt("themeMode", 0)) ?: ThemeMode.SYSTEM,
            monet = prefs.getBoolean("monet", false),
            hue = prefs.getInt("accentHue", -1),
            floating = prefs.getBoolean("floating", true),
            blur = prefs.getBoolean("blurBar", false),
            glass = prefs.getBoolean("glass", false),
            predictiveBack = prefs.getBoolean("swipeBack", false),
            scale = prefs.getInt("pageScale", 100),
        ).forDevice(dynamicColor, Build.VERSION.SDK_INT >= 33),
    )
        private set

    fun change(
        request: Appearance,
        effects: Boolean,
    ) {
        val next = value.changeTo(request, dynamicColor, effects)
        if (next == value) return
        value = next
        prefs.edit {
            putBoolean("miuix", next.miuix)
            putInt("themeMode", next.mode.ordinal)
            putBoolean("monet", next.monet)
            putInt("accentHue", next.hue)
            putBoolean("floating", next.floating)
            putBoolean("blurBar", next.blur)
            putBoolean("glass", next.glass)
            putBoolean("swipeBack", next.predictiveBack)
            putInt("pageScale", next.scale)
        }
    }
}
