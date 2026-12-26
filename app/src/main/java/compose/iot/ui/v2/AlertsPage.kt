package compose.iot.ui.v2

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.Hub
import compose.iot.core.Point
import compose.iot.core.Rule
import compose.iot.core.RuleType
import compose.iot.core.Workspace
import compose.iot.core.alerts.ALERT_CHANNEL
import compose.iot.core.alerts.abnormal
import compose.iot.core.alerts.alertsAllowed
import compose.iot.core.alerts.conditionText
import compose.iot.core.newId
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.ChoicePill
import compose.iot.ui.components.LinkButton
import compose.iot.ui.components.OptionPicker
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppSwitchPreference
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AlertsPage(
    hub: Hub,
    pointId: String?,
    onEdit: (RuleRoute) -> Unit,
) {
    val config by hub.config.collectAsStateWithLifecycle()
    val readings by hub.readings.collectAsStateWithLifecycle()
    val now by hub.now.collectAsStateWithLifecycle()
    val focus = remember(config.points, pointId) { pointId?.let { id -> config.points.find { it.id == id } } }
    val rules =
        remember(config.rules, pointId) {
            if (pointId == null) config.rules else config.rules.filter { it.pointId == pointId }
        }
    var deleting by rememberSaveable(pointId) { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { NotificationAccess() }
        if (focus != null) item { Text(config.label(focus), style = MiuixTheme.textStyles.headline1) }
        item {
            AppButton(
                onClick = { onEdit(RuleRoute(pointId, null)) },
                enabled = if (pointId == null) config.points.isNotEmpty() else focus != null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) { Text("添加告警规则") }
        }
        if (rules.isEmpty()) {
            item {
                DeviceHint(
                    when {
                        pointId != null && focus == null -> "数据点已删除"
                        config.points.isEmpty() -> "请先在设备页添加数据点"
                        else -> "暂无告警规则"
                    },
                )
            }
        }
        items(rules, key = { it.id }) { rule ->
            val point = remember(config.points, rule.pointId) { config.points.find { it.id == rule.pointId } } ?: return@items
            val paused =
                remember(config, point) {
                    !point.enabled || config.devices.none { it.id == point.deviceId && it.enabled } ||
                        config.sourceFor(point)?.enabled != true
                }
            val status =
                when {
                    !rule.enabled -> {
                        "已关闭"
                    }

                    paused -> {
                        "数据源、设备或数据点停用中"
                    }

                    else -> {
                        when (rule.abnormal(point, readings[point.id], now)) {
                            true -> "异常"
                            false -> "正常"
                            null -> "等待有效上报"
                        }
                    }
                }
            AppCard(Modifier.fillMaxWidth()) {
                if (focus == null) {
                    Text(
                        remember(config, point) { config.label(point) },
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
                        style = MiuixTheme.textStyles.subtitle,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                AppSwitchPreference(
                    title = rule.conditionText(point),
                    summary = "$status · 冷却 ${rule.cooldownSeconds} 秒 · ${if (rule.recovery) "恢复时通知" else "恢复时静默"}",
                    checked = rule.enabled,
                    onCheckedChange = { enabled -> hub.edit { it.replace(rule.copy(enabled = enabled)) } },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    LinkButton("删除", onClick = { deleting = rule.id }, destructive = true)
                    LinkButton("编辑", onClick = { onEdit(RuleRoute(pointId, rule.id)) })
                }
            }
        }
    }
    rules.find { it.id == deleting }?.let { rule ->
        ActionDialog(
            title = "删除告警规则？",
            onDismiss = { deleting = null },
            cancelText = "取消",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                hub.edit { old -> old.copy(rules = old.rules.filterNot { it.id == rule.id }) }
                deleting = null
            },
        ) {
            Text("删除后将停止监测这条规则，数据点和历史记录不会删除。")
        }
    }
}

private fun Workspace.replace(rule: Rule) = copy(rules = rules.map { if (it.id == rule.id) rule else it })

private fun Workspace.label(point: Point): String {
    val device = devices.find { it.id == point.deviceId }
    return listOfNotNull(sourceFor(point)?.name, device?.name, point.name).joinToString(" / ")
}

@Composable
private fun NotificationAccess() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.alertsAllowed()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = context.alertsAllowed() }
    val request =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            allowed = context.alertsAllowed()
        }
    AppCard(Modifier.fillMaxWidth()) {
        if (!allowed && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            AppButton(
                onClick = { request.launch(Manifest.permission.POST_NOTIFICATIONS) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) { Text("允许通知") }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
        AppArrowPreference(
            title = "系统通知设置",
            endActions = {
                Text(
                    if (allowed) "已开启" else "已关闭",
                    modifier = Modifier.padding(end = 6.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            },
            onClick = {
                val manager = context.getSystemService(android.app.NotificationManager::class.java)
                val intent =
                    if (manager?.areNotificationsEnabled() == true && manager.getNotificationChannel(ALERT_CHANNEL) != null) {
                        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, ALERT_CHANNEL)
                    } else {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    }
                context.startActivity(intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            },
        )
    }
}

@Serializable
internal data class RuleRoute(
    val pointId: String?,
    val ruleId: String?,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RuleEditor(
    hub: Hub,
    route: RuleRoute,
    close: () -> Unit,
) {
    val config = remember(hub) { hub.config.value }
    val focus = config.points.find { it.id == route.pointId }
    val original = config.rules.find { it.id == route.ruleId }
    if ((route.ruleId != null && original == null) || (route.pointId != null && focus == null)) {
        LaunchedEffect(route) { close() }
        return
    }
    var selected by rememberSaveable { mutableStateOf(original?.pointId ?: focus?.id) }
    val point = remember(config.points, selected) { config.points.find { it.id == selected } }
    var type by rememberSaveable { mutableStateOf(original?.type ?: RuleType.HIGH) }
    var limit by rememberSaveable {
        mutableStateOf(
            original
                ?.threshold
                ?.toString()
                ?.removeSuffix(".0")
                .orEmpty(),
        )
    }
    var cooldown by rememberSaveable { mutableStateOf((original?.cooldownSeconds ?: 300).toString()) }
    var recovery by rememberSaveable { mutableStateOf(original?.recovery ?: true) }
    var enabled by rememberSaveable { mutableStateOf(original?.enabled ?: true) }
    val threshold =
        limit.toDoubleOrNull()?.takeIf {
            when (type) {
                RuleType.OFFLINE -> it in 1.0..31536000.0 && it % 1 == 0.0
                RuleType.BATTERY -> it in 0.0..100.0
                else -> it.isFinite()
            }
        }
    val seconds = cooldown.toIntOrNull()?.takeIf { it in 0..31536000 }
    EditorForm(
        title = if (original == null) "添加告警规则" else "编辑告警规则",
        close = close,
        error =
            when {
                point == null -> {
                    "请选择要监测的数据点"
                }

                threshold == null -> {
                    when (type) {
                        RuleType.OFFLINE -> "未上报时长应为 1–31536000 秒"
                        RuleType.BATTERY -> "电量应为 0–100%"
                        else -> "请填写有效的告警阈值"
                    }
                }

                seconds == null -> {
                    "冷却时间应为 0–31536000 秒"
                }

                else -> {
                    null
                }
            },
        save = {
            if (point != null && threshold != null && seconds != null) {
                val rule = Rule(original?.id ?: newId(), point.id, type, threshold, seconds, recovery, enabled)
                hub.edit { old -> if (original == null) old.copy(rules = old.rules + rule) else old.replace(rule) }
                close()
            }
        },
    ) {
        FormSection("监测对象") {
            if (focus == null) {
                val labels =
                    remember(config.points, config.devices, config.sources) {
                        val sources = config.sources.associate { it.id to it.name }
                        val devices = config.devices.associate { it.id to listOfNotNull(sources[it.sourceId], it.name).joinToString(" / ") }
                        config.points.map { listOfNotNull(devices[it.deviceId], it.name).joinToString(" / ") }
                    }
                OptionPicker("数据点", point?.let { config.label(it) } ?: "请选择", labels, framed = false) {
                    selected = config.points[it].id
                }
            } else {
                Text(config.label(focus), style = MiuixTheme.textStyles.subtitle)
            }
        }
        if (point == null) return@EditorForm
        FormSection("触发条件") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RuleType.entries.forEach { option ->
                    ChoicePill(
                        label = option.label,
                        selected = type == option,
                        onClick = {
                            if (type != option) {
                                type = option
                                limit =
                                    when (option) {
                                        RuleType.OFFLINE -> point.staleSeconds.toString()
                                        RuleType.BATTERY -> "20"
                                        else -> ""
                                    }
                            }
                        },
                    )
                }
            }
            DeviceField(
                label =
                    when (type) {
                        RuleType.OFFLINE -> "未上报时长（秒）"
                        RuleType.BATTERY -> "电量不超过（%）"
                        else -> "${type.label}阈值" + if (point.unit.isBlank()) "" else "（${point.unit}）"
                    },
                value = limit,
                change = { limit = it },
                type =
                    when (type) {
                        RuleType.OFFLINE -> KeyboardType.Number
                        RuleType.BATTERY -> KeyboardType.Decimal
                        else -> KeyboardType.Text // Signed and scientific values must remain enterable.
                    },
            )
        }
        FormSection("通知设置") {
            DeviceField("冷却时间（秒）", cooldown, { cooldown = it }, type = KeyboardType.Number)
            AppSwitchPreference(recovery, { recovery = it }, "恢复时通知", insideMargin = PaddingValues(vertical = 6.dp))
            AppSwitchPreference(enabled, { enabled = it }, "启用规则", insideMargin = PaddingValues(vertical = 6.dp))
        }
    }
}
