// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (ThemePage.kt, Appearance.kt, PageScale.kt, SettingGlyph.kt, MainActivity.kt) — GPL-3.0
package compose.iot.ui.theme.page

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.LinkButton
import compose.iot.ui.design.AppSwitchPreference
import compose.iot.ui.design.AppTabs
import compose.iot.ui.design.clipRowFeedback
import compose.iot.ui.theme.LocalAppearance
import compose.iot.ui.theme.LocalAppearanceChange
import compose.iot.ui.theme.LocalEffectsSupported
import compose.iot.ui.theme.ThemeMode
import compose.iot.ui.theme.function.AppDock
import compose.iot.ui.theme.function.Tab
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
internal fun AppearancePage() {
    val appearance by rememberUpdatedState(LocalAppearance.current)
    val change = LocalAppearanceChange.current
    val supported = LocalEffectsSupported.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsSection("明暗与配色") { ThemeSettings() }
        SettingsSection("底部导航") {
            DockPreview()
            AppSwitchPreference(
                title = "悬浮底栏",
                checked = appearance.floating,
                onCheckedChange = { change(appearance.copy(floating = it)) },
            )
            AppSwitchPreference(
                title = "背景模糊",
                checked = appearance.blur,
                enabled = supported,
                onCheckedChange = { change(appearance.copy(blur = it)) },
            )
            AppSwitchPreference(
                title = "液态玻璃",
                checked = appearance.glass,
                enabled = supported,
                onCheckedChange = { change(appearance.copy(glass = it)) },
            )
            if (!supported) {
                Text(
                    if (Build.VERSION.SDK_INT < 33) "模糊与玻璃效果需要 Android 13+" else "此设备不支持模糊与玻璃效果",
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        SettingsSection("手势与显示") {
            AppSwitchPreference(
                title = "预测性返回手势",
                summary = if (Build.VERSION.SDK_INT < 34) "手势预览需要 Android 14+" else null,
                checked = appearance.predictiveBack,
                onCheckedChange = { change(appearance.copy(predictiveBack = it)) },
            )
            PageScaleSetting(appearance.scale) { change(appearance.copy(scale = it)) }
        }
    }
}

@Composable
private fun ThemeSettings() {
    val appearance by rememberUpdatedState(LocalAppearance.current)
    val change = LocalAppearanceChange.current
    val available = Build.VERSION.SDK_INT >= 31
    val labelSize =
        with(LocalDensity.current) {
            MiuixTheme.textStyles.body2.fontSize
                .toDp()
        }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 4.dp)) {
        AppTabs(
            tabs = modeLabels,
            selectedTabIndex = appearance.mode.ordinal,
            onTabSelected = { change(appearance.copy(mode = ThemeMode.entries[it])) },
            minWidth = labelSize * 4 + 12.dp,
            height = maxOf(48.dp, labelSize * 2 + 8.dp),
        )
    }
    AppSwitchPreference(
        title = "动态配色",
        summary = if (available) null else "需要 Android 12+",
        checked = appearance.monet,
        enabled = available,
        onCheckedChange = { change(appearance.copy(monet = it)) },
    )
    AnimatedVisibility(visible = appearance.monet) {
        AccentPicker(appearance.hue) { change(appearance.copy(hue = it)) }
    }
}

@Composable
private fun DockPreview() {
    val colors = MiuixTheme.colorScheme
    val source = if (LocalAppearance.current.blur) rememberLayerBackdrop() else null
    var tab by rememberSaveable { mutableStateOf(Tab.SETTINGS) }
    Box(Modifier.fillMaxWidth().heightIn(min = 116.dp), contentAlignment = Alignment.Center) {
        // Record only the instrument trace, never the dock that samples it.
        Spacer(
            Modifier
                .matchParentSize()
                .then(if (source != null) Modifier.layerBackdrop(source) else Modifier)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val accent = colors.primary
                    val base = lerp(colors.surfaceContainer, accent, .10f)
                    val grid = colors.onSurface.copy(alpha = .09f)
                    val step = h / 5f
                    val trace =
                        Path().apply {
                            moveTo(0f, h * .68f)
                            lineTo(w * .14f, h * .68f)
                            lineTo(w * .23f, h * .13f)
                            lineTo(w * .32f, h * .13f)
                            lineTo(w * .44f, h * .87f)
                            lineTo(w * .52f, h * .87f)
                            lineTo(w * .61f, h * .42f)
                            lineTo(w * .69f, h * .42f)
                            lineTo(w * .76f, h * .12f)
                            lineTo(w * .86f, h * .12f)
                            lineTo(w * .94f, h * .61f)
                            lineTo(w, h * .61f)
                        }
                    val area =
                        Path().apply {
                            addPath(trace)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                    val fill = Brush.verticalGradient(listOf(accent.copy(.64f), accent.copy(.05f)))
                    val stroke = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round)
                    onDrawBehind {
                        drawRect(base)
                        for (i in 1..4) drawLine(grid, Offset(0f, i * step), Offset(w, i * step))
                        for (i in 1..(w / step).toInt()) drawLine(grid, Offset(i * step, 0f), Offset(i * step, h))
                        drawPath(area, fill)
                        drawPath(trace, accent, style = stroke)
                    }
                },
        )
        AppDock(selected = tab, onSelect = { tab = it }, backdrop = source, preview = true)
    }
}

private const val MIN_SCALE = 85
private const val MAX_SCALE = 120
private const val SCALE_STEP = 5
private const val SCALE_STEPS = (MAX_SCALE - MIN_SCALE) / SCALE_STEP - 1
private const val SCALE_TITLE = "界面缩放"
private val scaleRange = MIN_SCALE.toFloat()..MAX_SCALE.toFloat()

@Composable
private fun PageScaleSetting(
    current: Int,
    onChange: (Int) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var preview by remember(current) { mutableIntStateOf(current) }
    val move: (Float) -> Unit = { preview = (it.coerceIn(scaleRange) / SCALE_STEP).roundToInt() * SCALE_STEP }
    SliderPreference(
        title = SCALE_TITLE,
        value = preview.toFloat(),
        valueText = "$preview%",
        valueRange = scaleRange,
        steps = SCALE_STEPS,
        showKeyPoints = true,
        hapticEffect = SliderDefaults.SliderHapticEffect.Step,
        onValueChange = move,
        // Commit after the drag: a density change during the gesture would move the track.
        onValueChangeFinished = { onChange(preview) },
        onClick = { editing = true },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier =
            Modifier.clipRowFeedback().clearAndSetSemantics {
                contentDescription = SCALE_TITLE
                stateDescription = "$preview%"
                progressBarRangeInfo = ProgressBarRangeInfo(preview.toFloat(), scaleRange, SCALE_STEPS)
                // Native SetProgress does not trigger onValueChangeFinished.
                setProgress {
                    if (!it.isFinite()) return@setProgress false
                    move(it)
                    onChange(preview)
                    true
                }
                onClick("精确调整") {
                    editing = true
                    true
                }
            },
    )
    if (editing) {
        var draft by rememberSaveable(current) { mutableIntStateOf(current) }
        ActionDialog(
            title = SCALE_TITLE,
            onDismiss = { editing = false },
            cancelText = "取消",
            onConfirm = {
                editing = false
                onChange(draft)
            },
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ScaleButton("−", "缩小 5%", draft > MIN_SCALE) {
                    draft = (draft - SCALE_STEP).coerceAtLeast(MIN_SCALE)
                }
                Text(
                    "$draft%",
                    Modifier.weight(1f),
                    style = MiuixTheme.textStyles.title2,
                    color = MiuixTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                ScaleButton("+", "放大 5%", draft < MAX_SCALE) {
                    draft = (draft + SCALE_STEP).coerceAtMost(MAX_SCALE)
                }
            }
            LinkButton("重置", onClick = { draft = 100 }, enabled = draft != 100, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun ScaleButton(
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier =
            Modifier.size(48.dp).semantics {
                contentDescription = description
                if (!enabled) disabled()
            },
        backgroundColor = colors.secondaryContainer,
        cornerRadius = 12.dp,
    ) {
        Text(label, style = MiuixTheme.textStyles.title2, color = if (enabled) colors.primary else colors.onSurface.copy(.38f))
    }
}
