// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (ThemePage.kt, Appearance.kt, PageScale.kt, SettingGlyph.kt, MainActivity.kt) — GPL-3.0
package compose.iot.ui.theme.page

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.LinkButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.themeCardRadius
import compose.iot.ui.theme.*
import compose.iot.ui.theme.function.AppDock
import compose.iot.ui.theme.function.Tab
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent as MiRow
import top.yukonga.miuix.kmp.basic.Slider as MiSlider
import top.yukonga.miuix.kmp.basic.SliderDefaults as MiSliderDefaults
import top.yukonga.miuix.kmp.basic.Switch as MiSwitch

@Composable
internal fun AppearancePage() {
    val appearance by rememberUpdatedState(LocalAppearance.current)
    val change = LocalAppearanceChange.current
    val supported = LocalEffectsSupported.current
    val unavailable = if (Build.VERSION.SDK_INT < 33) "需要 Android 13 或更高版本" else "此设备不支持运行时着色器"
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (appearance.miuix) 12.dp else 16.dp)
            .padding(top = 6.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingsSection("界面风格") { ThemeSettings() }
        Column(
            Modifier.widthIn(max = 680.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsHeading("底部导航")
            DockPreview()
            AppCard(modifier = Modifier.fillMaxWidth()) {
                EffectRow(ToolGlyph.Floating, "悬浮底栏", "左右滑动底栏，松手切换页面", appearance.floating) {
                    change(appearance.copy(floating = it))
                }
                EffectRow(
                    ToolGlyph.Blur,
                    "背景模糊",
                    if (supported) "实时模糊底栏后方的内容" else unavailable,
                    appearance.blur,
                    supported,
                ) {
                    change(appearance.copy(blur = it))
                }
                EffectRow(
                    ToolGlyph.Glass,
                    "液态玻璃",
                    if (supported) "开启悬浮与模糊，加入边缘折射和高光" else unavailable,
                    appearance.glass,
                    supported,
                ) {
                    change(appearance.copy(glass = it))
                }
            }
            AppCard(modifier = Modifier.fillMaxWidth()) {
                EffectRow(
                    ToolGlyph.BackGesture,
                    "预测性返回手势",
                    "Android 14 及以上使用手势返回时，可预览上一页",
                    appearance.predictiveBack,
                ) {
                    change(appearance.copy(predictiveBack = it))
                }
                PageScaleSetting(appearance.scale) { change(appearance.copy(scale = it)) }
            }
        }
    }
}

@Composable
private fun DockPreview() {
    val c = MaterialTheme.colorScheme
    val previewSource = if (LocalAppearance.current.blur) rememberLayerBackdrop() else null
    var tab by rememberSaveable { mutableStateOf(Tab.SETTINGS) }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 114.dp).clip(RoundedCornerShape(themeCardRadius)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .matchParentSize()
                .then(
                    if (previewSource != null) {
                        Modifier.layerBackdrop(previewSource)
                    } else {
                        Modifier
                    },
                ),
        ) {
            drawRect(
                Brush.linearGradient(
                    listOf(
                        c.secondaryContainer,
                        c.surfaceContainerHighest,
                        c.primaryContainer,
                    ),
                ),
            )
            drawCircle(
                c.primary.copy(.46f),
                size.height * .58f,
                Offset(size.width * .24f, size.height * .79f),
            )
            drawCircle(
                c.tertiary.copy(.64f),
                size.height * .53f,
                Offset(size.width * .74f, size.height * .16f),
            )
            drawLine(
                c.surface.copy(.65f),
                Offset(size.width * .45f, 0f),
                Offset(size.width * .64f, size.height),
                size.height * .1f,
            )
        }
        AppDock(selected = tab, onSelect = { tab = it }, backdrop = previewSource, preview = true)
    }
}

@Composable
private fun ThemeSettings() {
    val appearance by rememberUpdatedState(LocalAppearance.current)
    val change = LocalAppearanceChange.current
    val available = Build.VERSION.SDK_INT >= 31
    val note =
        when {
            !available -> "需要 Android 12 或更高版本"
            appearance.monet -> "动态配色 · ${accentName(appearance.hue)}"
            appearance.miuix -> "固定配色 · 澎湃蓝"
            else -> "固定配色 · 靛蓝"
        }
    StylePicker(appearance.miuix, appearance.monet) { change(appearance.copy(miuix = it)) }
    ThemeModeRow(appearance.mode.ordinal) {
        change(appearance.copy(mode = ThemeMode.entries[it]))
    }
    EffectRow(ToolGlyph.Monet, "Monet 取色", note, appearance.monet, available) {
        change(appearance.copy(monet = it))
    }
    Reveal(appearance.monet) {
        AccentPicker(appearance.hue) { change(appearance.copy(hue = it)) }
    }
}

@Composable
private fun StylePicker(
    mi: Boolean,
    monet: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (style in listOf(false, true)) {
            val selected = mi == style
            val name = if (style) "MIUIX" else "MD3E"
            val tint =
                when {
                    monet -> {
                        c.primary
                    }

                    style -> {
                        if (isSystemInDarkTheme()) {
                            Color(0xFF72AAFF)
                        } else {
                            Color(0xFF3478F6)
                        }
                    }

                    else -> {
                        if (isSystemInDarkTheme()) {
                            Color(0xffC1C2FF)
                        } else {
                            Color(0xFF4B55A5)
                        }
                    }
                }
            Surface(
                selected = selected,
                onClick = { if (!selected) onSelect(style) },
                modifier = Modifier.weight(1f),
                color = if (selected) c.primaryContainer else c.surfaceContainerHighest,
                shape = RoundedCornerShape(if (mi) 16.dp else 18.dp),
                border = if (selected) BorderStroke(2.dp, c.primary) else null,
            ) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Canvas(Modifier.fillMaxWidth().height(53.dp)) {
                        val w = size.width
                        val h = size.height

                        fun bar(
                            x: Float,
                            y: Float,
                            width: Float,
                            height: Float,
                            r: Float,
                            color: Color,
                        ) {
                            drawRoundRect(
                                color,
                                Offset(x * w, y * h),
                                Size(
                                    width * w,
                                    height * h,
                                ),
                                CornerRadius(r * h),
                            )
                        }
                        bar(0f, 0f, .41f, .095f, .05f, c.onSurface.copy(alpha = .72f))
                        if (style) {
                            for (i in 0..1) {
                                val y = .21f + i * .41f
                                bar(0f, y, 1f, .36f, .1f, c.surfaceContainer)
                                bar(
                                    .08f,
                                    y + .14f,
                                    .4f,
                                    .08f,
                                    .04f,
                                    c.onSurfaceVariant.copy(alpha = .5f),
                                )
                                bar(
                                    .73f,
                                    y + .09f,
                                    .2f,
                                    .18f,
                                    .09f,
                                    if (i == 0) tint else c.outlineVariant,
                                )
                            }
                        } else {
                            bar(0f, .21f, 1f, .39f, .19f, tint)
                            bar(0f, .67f, .48f, .33f, .11f, tint.copy(alpha = .30f))
                            bar(.52f, .67f, .48f, .33f, .11f, tint.copy(alpha = .18f))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            name,
                            Modifier.weight(1f),
                            color = c.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        if (selected) {
                            Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = c.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeModeRow(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val mi = LocalAppearance.current.miuix
    val labelSize =
        with(LocalDensity.current) {
            MiuixTheme.textStyles.body2.fontSize
                .toDp()
        }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "外观模式",
            Modifier.padding(start = 4.dp),
            style = MaterialTheme.typography.titleMedium,
            color = c.onSurface,
        )
        if (mi) {
            TabRowWithContour(
                tabs = modeLabels,
                selectedTabIndex = selected,
                onTabSelected = onSelect,
                modifier = Modifier.fillMaxWidth(),
                minWidth = labelSize * modeLabels.maxOf { it.length } + 12.dp,
                maxWidth = 600.dp,
                height = maxOf(40.dp, labelSize * 2 + 8.dp),
                itemSpacing = 3.dp,
            )
        } else {
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                modeLabels.forEachIndexed { index, name ->
                    val chosen = index == selected
                    val start = if (index == 0 || chosen) 24.dp else 7.dp
                    val end = if (index == modeLabels.lastIndex || chosen) 24.dp else 7.dp
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(start, end, end, start))
                            .background(if (chosen) c.primary else c.surfaceContainerHighest)
                            .selectable(chosen, role = Role.RadioButton) {
                                onSelect(index)
                            }.heightIn(min = 46.dp)
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            name,
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            color = if (chosen) c.onPrimary else c.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectRow(
    glyph: ToolGlyph,
    name: String,
    summary: String,
    on: Boolean,
    enabled: Boolean = true,
    change: (Boolean) -> Unit,
) {
    if (LocalAppearance.current.miuix) {
        MiRow(
            title = name,
            role = Role.Switch,
            modifier = Modifier.semantics { if (!enabled) disabled() },
            startAction = { ToolIcon(glyph, enabled) },
            summary = summary,
            enabled = enabled,
            insideMargin = PaddingValues(20.dp, 14.dp),
            onClick = { change(!on) },
            endActions = { MiSwitch(on, null, enabled = enabled) },
        )
    } else {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = on,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = change,
                ).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ToolIcon(glyph, enabled)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(on, null, enabled = enabled)
        }
    }
}

@Composable
private fun Reveal(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter =
            expandVertically(
                tween(180, easing = LinearOutSlowInEasing),
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(130)),
        exit = shrinkVertically(tween(135), shrinkTowards = Alignment.Top) + fadeOut(tween(85)),
    ) {
        content()
    }
}

private const val MIN_SCALE = 85
private const val MAX_SCALE = 120
private const val SCALE_STEP = 5
private const val SCALE_STEPS = (MAX_SCALE - MIN_SCALE) / SCALE_STEP - 1
private const val SCALE_TITLE = "界面缩放"
private const val SCALE_SUMMARY = "调整全局显示比例"

@Composable
private fun PageScaleSetting(
    current: Int,
    onChange: (Int) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val range = MIN_SCALE.toFloat()..MAX_SCALE.toFloat()
    val state = remember(current) { SliderState(current.toFloat(), SCALE_STEPS, range) }
    val preview = state.value.roundToInt()
    val move: (Float) -> Unit = { state.value = ((it / SCALE_STEP).roundToInt() * SCALE_STEP).toFloat() }
    // Commit after the drag: a density change during the gesture would move the track.
    val finish: () -> Unit = { onChange(state.value.roundToInt()) }
    val slider =
        Modifier.fillMaxWidth().semantics {
            contentDescription = SCALE_TITLE
            stateDescription = "$preview%"
            setProgress {
                move(it.coerceIn(range))
                finish()
                true
            }
        }
    if (LocalAppearance.current.miuix) {
        ArrowPreference(
            title = SCALE_TITLE,
            summary = SCALE_SUMMARY,
            insideMargin = PaddingValues(20.dp, 14.dp),
            startAction = { ToolIcon(ToolGlyph.ScreenScale) },
            endActions = {
                Text(
                    "$preview%",
                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    style = MiuixTheme.textStyles.body2,
                )
            },
            onClick = { editing = true },
            holdDownState = editing,
            bottomAction = {
                MiSlider(
                    value = preview.toFloat(),
                    onValueChange = move,
                    onValueChangeFinished = finish,
                    valueRange = range,
                    modifier = slider,
                    steps = SCALE_STEPS,
                    showKeyPoints = true,
                    hapticEffect = MiSliderDefaults.SliderHapticEffect.Step,
                )
            },
        )
    } else {
        val colors = MaterialTheme.colorScheme
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { editing = true }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ToolIcon(ToolGlyph.ScreenScale)
            Column(Modifier.weight(1f)) {
                Text(SCALE_TITLE, style = MaterialTheme.typography.titleMedium)
                Text(
                    SCALE_SUMMARY,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Text("$preview%", style = MaterialTheme.typography.titleSmall, color = colors.primary)
            Text("›", fontSize = 24.sp, color = colors.onSurfaceVariant)
        }
        Slider(
            state = state,
            onValueChange = move,
            onValueChangeFinished = finish,
            modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 10.dp).then(slider),
        )
    }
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
                IconButton(
                    onClick = { draft = (draft - SCALE_STEP).coerceAtLeast(MIN_SCALE) },
                    enabled = draft > MIN_SCALE,
                    modifier = Modifier.semantics { contentDescription = "缩小 5%" },
                ) {
                    Text("−", fontSize = 24.sp)
                }
                Text(
                    "$draft%",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                IconButton(
                    onClick = { draft = (draft + SCALE_STEP).coerceAtMost(MAX_SCALE) },
                    enabled = draft < MAX_SCALE,
                    modifier = Modifier.semantics { contentDescription = "放大 5%" },
                ) {
                    Text("+", fontSize = 24.sp)
                }
            }
            LinkButton("重置", onClick = { draft = 100 }, enabled = draft != 100, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

internal enum class ToolGlyph(
    val path: String,
) {
    Theme(
        "M2 5Q2 2 5 2H9Q10.5 2 10.5 3.5V12Q10.5 13.5 9 13.5H3.5Q2 13.5 2 12Z M13 3.5Q13 2 14.5 2H19Q22 2 22 5V7Q22 8.5 20.5 8.5H14.5Q13 8.5 13 7Z M2 17.5Q2 16 3.5 16H9Q10.5 16 10.5 17.5V20.5Q10.5 22 9 22H5Q2 22 2 19Z M13 12.5Q13 11 14.5 11H20.5Q22 11 22 12.5V19Q22 22 19 22H14.5Q13 22 13 20.5Z",
    ),
    Monet(
        "M12 2C5 2 1 7 1 12C1 18 6 22 12 22C16 22 13 18 15 17C17 16 23 18 23 12C23 6 18 2 12 2Z M4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0 M7.5 7.8a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0 M13 7.4a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0 M17 11.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0",
    ),
    ScreenScale(
        "M4 3H20Q23 3 23 6V15Q23 18 20 18H4Q1 18 1 15V6Q1 3 4 3Z M4 5H20Q21 5 21 6V15Q21 16 20 16H4Q3 16 3 15V6Q3 5 4 5Z M6 20H18V22H6Z M5 10H7V12H10V14H5Z M14 7H19V11H17V9H14Z",
    ),
    BackGesture(
        "M4 6H15A1 1 0 0 1 15 8H4A1 1 0 0 1 4 6Z M4 11H12A1 1 0 0 1 12 13H4A1 1 0 0 1 4 11Z M4 16H15A1 1 0 0 1 15 18H4A1 1 0 0 1 4 16Z M20.7 7.7A1 1 0 0 0 19.3 7.7L15.7 11.3A1 1 0 0 0 15.7 12.7L19.3 16.3A1 1 0 0 0 20.7 14.9L17.8 12L20.7 9.1A1 1 0 0 0 20.7 7.7Z",
    ),
    Floating(
        "M3 6Q3 2 7 2H17Q21 2 21 6V12H18.5V6Q18.5 4.5 17 4.5H7Q5.5 4.5 5.5 6V12H3Z M5 14H19A4 4 0 0 1 19 22H5A4 4 0 0 1 5 14Z M4 18a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0",
    ),
    Blur(
        "M11 2A10 10 0 0 0 11 22Z M13.5 3H16V5.5H13.5Z M13.5 8H16V10.5H13.5Z M13.5 13H16V15.5H13.5Z M13.5 18H16V20.5H13.5Z M18.5 8H21V10.5H18.5Z M18.5 13H21V15.5H18.5Z",
    ),
    Glass(
        "M12 1C10 4 3.5 10 3.5 14A8.5 8.5 0 0 0 20.5 14C20.5 10 14 4 12 1Z M6 14H8.5Q9 17 12 17.5V20Q6.5 19.5 6 14Z",
    ),
}

@Composable
internal fun ToolIcon(
    glyph: ToolGlyph,
    enabled: Boolean = true,
) {
    val mi = LocalAppearance.current.miuix
    val tone = if (mi) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
    val path =
        remember(glyph) {
            PathParser().parsePathString(glyph.path).toPath().apply {
                fillType = PathFillType.EvenOdd
            }
        }
    val icon = if (mi) Modifier.padding(end = 6.dp).size(22.dp) else Modifier.size(24.dp)
    Canvas(icon) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            drawPath(path, tone, alpha = if (enabled) 1f else .38f)
        }
    }
}
