package compose.iot.ui.v2

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import compose.iot.core.Hub
import compose.iot.core.Point
import compose.iot.core.Reading
import compose.iot.ui.components.*
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppTabs
import compose.iot.ui.design.AppTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class HistoryRange(
    val label: String,
    val minutes: Long,
) {
    QUARTER("15 分钟", 15),
    HOUR("1 小时", 60),
    DAY("24 小时", 1440),
    WEEK("7 天", 10080),
    ALL("全部", 0),
}

private val rangeLabels = HistoryRange.entries.map { it.label }

// The picker can stay open across configuration changes. Don't re-query a moving time window
// when the user returns, or put the measurements into an Android saved state bundle.
internal class HistoryExport : ViewModel() {
    var pending: Pair<Point, List<Reading>>? = null

    fun finish(
        uri: Uri?,
        resolver: ContentResolver,
        hub: Hub,
    ) {
        val snapshot = pending
        pending = null
        if (uri == null) return
        if (snapshot == null) {
            hub.notify("历史快照已失效，请重新导出")
            return
        }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val output = resolver.openOutputStream(uri, "wt") ?: throw IOException()
                    output.bufferedWriter().use { it.writeHistoryCsv(snapshot.first, snapshot.second) }
                }
                hub.notify("已导出 ${snapshot.second.size} 条记录")
            } catch (_: IOException) {
                hub.notify("写入 CSV 失败，请检查可用空间和保存位置")
            } catch (_: SecurityException) {
                hub.notify("没有写入此位置的权限")
            } catch (_: IllegalArgumentException) {
                hub.notify("保存位置无效，请重新选择")
            }
        }
    }
}

@Composable
fun HistoryPage(
    hub: Hub,
    pointId: String,
) {
    val config by hub.config.collectAsStateWithLifecycle()
    val point = config.points.firstOrNull { it.id == pointId }
    if (point == null) {
        AppCard(Modifier.fillMaxWidth().padding(16.dp)) {
            BasicComponent(title = "找不到该数据点")
        }
        return
    }
    val export: HistoryExport = viewModel()
    val resolver = LocalContext.current.applicationContext.contentResolver
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            export.finish(uri, resolver, hub)
        }
    var range by rememberSaveable(pointId) { mutableStateOf(HistoryRange.ALL) }
    var clear by remember(pointId) { mutableStateOf(false) }
    var retention by remember(pointId) { mutableStateOf(false) }
    val formatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault()) }
    val series =
        key(pointId, range) {
            val history =
                remember(hub) {
                    val source = hub.history(pointId)
                    val window =
                        if (range == HistoryRange.ALL) {
                            source
                        } else {
                            val duration = range.minutes * 60_000L
                            combine(source, hub.now) { samples, tick ->
                                // A fresh reading can arrive just before the next clock tick.
                                val end = maxOf(tick, System.currentTimeMillis())
                                historyWindow(samples, end - duration, end)
                            }
                        }
                    window.distinctUntilChanged().map(::HistorySeries).flowOn(Dispatchers.Default)
                }
            history.collectAsStateWithLifecycle(initialValue = null).value
        }
    val hasRecords = series != null && series.samples.isNotEmpty()
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "point") {
            Text(point.name, Modifier.semantics { heading() }, style = MiuixTheme.textStyles.title3)
        }
        item(key = "range") {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            AppTabs(
                tabs = rangeLabels,
                selectedTabIndex = range.ordinal,
                onTabSelected = { range = HistoryRange.entries[it] },
                minWidth = 58.dp * scale,
                height = 22.dp + 24.dp * scale,
            )
        }
        item(key = "summary") {
            AppCard(Modifier.fillMaxWidth()) {
                when {
                    series == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
                    series.samples.isEmpty() -> BasicComponent(title = "所选范围内暂无记录")
                    else -> HistorySummary(series, point)
                }
            }
        }
        item(key = "actions") {
            AppCard(Modifier.fillMaxWidth()) {
                AppArrowPreference(
                    title = "保留设置",
                    summary = "所有数据点 · ${config.historyDays} 天 · 每点最多 ${config.historyLimit} 条",
                    onClick = { retention = true },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppButton(
                            enabled = hasRecords,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            onClick = {
                                if (series != null) {
                                    export.pending = point to series.samples
                                    try {
                                        picker.launch("AIoT-${System.currentTimeMillis()}.csv")
                                    } catch (_: ActivityNotFoundException) {
                                        export.pending = null
                                        hub.notify("无法打开文件选择器")
                                    }
                                }
                            },
                        ) { Text("导出 CSV") }
                        LinkButton("清除历史", onClick = { clear = true }, enabled = hasRecords, destructive = true)
                    }
                    DeviceHint("CSV 仅包含所选范围内的记录，明文保存，请妥善保管。")
                }
            }
        }
        if (series != null && hasRecords) {
            item(key = "details") {
                SmallTitle(
                    text = "明细 · 由新到旧",
                    modifier = Modifier.semantics { heading() },
                    insideMargin = PaddingValues(horizontal = 4.dp),
                )
            }
            items(series.samples, contentType = { "reading" }) { sample ->
                val timestamp =
                    remember(sample.time, formatter) {
                        if (sample.time == 0L) "时间未知" else formatter.format(Instant.ofEpochMilli(sample.time))
                    }
                AppCard(Modifier.fillMaxWidth()) {
                    SelectionContainer {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                timestamp,
                                modifier = Modifier.weight(1f),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Text(sample.value + point.unit, Modifier.weight(1f), textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
    if (clear) {
        ActionDialog(
            title = "清除全部历史？",
            onDismiss = { clear = false },
            confirmText = "全部清除",
            cancelText = "取消",
            destructive = true,
            onConfirm = {
                clear = false
                hub.clearHistory(point.id)
            },
        ) {
            Text("将永久删除“${point.name}”所有时段的历史，包括未显示的记录。当前值不受影响。")
        }
    }
    if (retention) {
        RetentionDialog(config.historyDays, config.historyLimit, { retention = false }) { days, limit ->
            retention = false
            hub.edit { it.copy(historyDays = days, historyLimit = limit) }
        }
    }
}

@Composable
private fun HistorySummary(
    series: HistorySeries,
    point: Point,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("共 ${series.samples.size} 条 · ${series.count} 条数值", style = MiuixTheme.textStyles.headline1)
        if (series.count > 0) {
            HistoryChart(series, point.staleSeconds, Modifier.height(176.dp))
            val average =
                remember(series) {
                    val decimal = BigDecimal.valueOf(series.mean).round(MathContext(8)).stripTrailingZeros()
                    if (decimal.scale() in -8..12) decimal.toPlainString() else decimal.toString()
                }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Statistic("最小值", "${series.minimum}${point.unit}")
                Statistic("最大值", "${series.maximum}${point.unit}")
                Statistic("平均值", average + point.unit)
            }
            DeviceHint("仅统计数值，非数值及间隔超过 ${point.staleSeconds} 秒处断线。")
        }
    }
}

@Composable
private fun Statistic(
    label: String,
    value: String,
) {
    Column {
        Text(label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(value, style = MiuixTheme.textStyles.headline1, color = MiuixTheme.colorScheme.primary)
    }
}

@Composable
private fun RetentionDialog(
    initialDays: Int,
    initialLimit: Int,
    close: () -> Unit,
    save: (Int, Int) -> Unit,
) {
    var days by rememberSaveable { mutableStateOf(initialDays.toString()) }
    var limit by rememberSaveable { mutableStateOf(initialLimit.toString()) }
    val validDays = (days.toIntOrNull() ?: 0) in 1..3650
    val validLimit = (limit.toIntOrNull() ?: 0) in 1..100000
    ActionDialog(
        title = "历史保留设置",
        onDismiss = close,
        confirmText = "确认应用",
        cancelText = "取消",
        confirmEnabled = validDays && validLimit,
        onConfirm = { save(days.toInt(), limit.toInt()) },
    ) {
        Text("应用到所有数据点。超出任一限制的旧记录将被永久删除。")
        AppTextField(
            value = days,
            onValueChange = { days = it },
            label = "保留天数",
            modifier = Modifier.fillMaxWidth().semantics { if (!validDays) error("保留天数应为 1–3650") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        DeviceHint("保留天数应为 1–3650。", error = !validDays)
        AppTextField(
            value = limit,
            onValueChange = { limit = it },
            label = "每点记录上限",
            modifier = Modifier.fillMaxWidth().semantics { if (!validLimit) error("每点记录上限应为 1–100000") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        DeviceHint("每点记录上限应为 1–100000。", error = !validLimit)
    }
}
