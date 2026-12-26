package compose.iot.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.AiotApp
import compose.iot.MainActivity
import compose.iot.core.Command
import compose.iot.core.Hub
import compose.iot.core.Link
import compose.iot.core.Point
import compose.iot.core.Protocol
import compose.iot.core.Workspace
import compose.iot.core.commandLabel
import compose.iot.core.readingStatus
import compose.iot.ui.components.ChoicePill
import compose.iot.ui.components.LinkButton
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppRadioOption
import compose.iot.ui.design.AppTextField
import compose.iot.ui.design.AppTopBar
import compose.iot.ui.theme.AppTheme
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Only immutable, explicit widget intents enter this non-exported activity. Launching never sends. */
class WidgetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id !in widgetIds()) {
            finish()
            return
        }
        val hub = (application as AiotApp).hub
        val bound = boundPoint(id)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) {
                    val ready by hub.ready.collectAsStateWithLifecycle()
                    if (!ready) {
                        val failure by hub.failure.collectAsStateWithLifecycle()
                        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
                            val message = failure
                            if (message == null) CircularProgressIndicator() else Text(message, color = MiuixTheme.colorScheme.error)
                        }
                        return@Surface
                    }
                    val config by hub.config.collectAsStateWithLifecycle()
                    val point = config.points.find { it.id == bound }
                    val control = intent.action == CONTROL && point?.writable == true
                    Column(Modifier.safeDrawingPadding().imePadding()) {
                        AppTopBar(
                            title = if (control) "快捷控制" else "选择桌面数据点",
                            actions = { LinkButton("关闭", onClick = { finish() }) },
                            defaultWindowInsetsPadding = false,
                        )
                        if (control) {
                            ControlPoint(hub, config, point) { value ->
                                // A second launcher or a removed widget must not leave a live control behind.
                                if (id in widgetIds() && boundPoint(id) == point.id && hub.config.value == config) {
                                    hub.send(point.id, value)
                                } else {
                                    finish()
                                }
                            }
                        } else {
                            PickPoint(config, bound) { selected ->
                                if (id in widgetIds() &&
                                    hub.config.value.points
                                        .any { it.id == selected.id }
                                ) {
                                    bindPoint(id, selected.id)
                                }
                                finish()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val obscured = MotionEvent.FLAG_WINDOW_IS_OBSCURED or MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED
        return event.flags and obscured != 0 || super.dispatchTouchEvent(event)
    }

    @Composable
    private fun PickPoint(
        config: Workspace,
        bound: String?,
        choose: (Point) -> Unit,
    ) {
        val locations =
            remember(config.devices, config.sources) {
                val sources = config.sources.associate { it.id to it.name }
                config.devices.associate { it.id to listOfNotNull(sources[it.sourceId], it.name).joinToString(" / ") }
            }
        var query by rememberSaveable { mutableStateOf("") }
        val searchable = config.points.size > 8
        val points =
            remember(config.points, locations, query) {
                val term = query.trim()
                if (!searchable || term.isEmpty()) {
                    config.points
                } else {
                    config.points.filter {
                        it.name.contains(term, ignoreCase = true) || locations[it.deviceId].orEmpty().contains(term, ignoreCase = true)
                    }
                }
            }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "选中的数据会显示在桌面上。应用停止运行时可能暂停刷新，请留意更新时间。控制指令需在应用内确认。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (searchable) {
                item {
                    AppTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "搜索数据点、设备或数据源",
                        useLabelAsPlaceholder = true,
                    )
                }
            }
            if (config.points.isEmpty()) {
                item { Text("暂无数据点，请先添加设备。") }
                item {
                    AppButton(
                        onClick = {
                            startActivity(Intent(this@WidgetActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            finish()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) { Text("打开 AIoT") }
                }
            } else if (points.isEmpty()) {
                item { Text("未找到匹配的数据点") }
            }
            items(points, key = { it.id }) { point ->
                AppCard(Modifier.fillMaxWidth()) {
                    AppRadioOption(
                        title = point.name,
                        summary = "${locations[point.deviceId].orEmpty()} · ${if (point.writable) "可控制" else "只读"}",
                        selected = point.id == bound,
                        onClick = { choose(point) },
                    )
                }
            }
        }
    }
}

private fun Workspace.location(point: Point): String {
    val device = devices.find { it.id == point.deviceId }
    return listOfNotNull(sourceFor(point)?.name, device?.name).joinToString(" / ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlPoint(
    hub: Hub,
    config: Workspace,
    point: Point,
    send: (String) -> Unit,
) {
    val links by hub.links.collectAsStateWithLifecycle()
    val readings by hub.readings.collectAsStateWithLifecycle()
    val commands by hub.commands.collectAsStateWithLifecycle()
    val now by hub.now.collectAsStateWithLifecycle()
    val command = commands[point.id]
    val reading = readings[point.id]
    val source = config.sourceFor(point) ?: return
    val active = source.enabled && point.enabled && config.devices.any { it.id == point.deviceId && it.enabled }
    val connected = active && links[source.id] == Link.CONNECTED
    val actions = remember(point, source.protocol) { point.presets(source.protocol) }
    var value by rememberSaveable(point.id) { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    remember(config, point) { config.location(point) },
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(point.name, style = MiuixTheme.textStyles.title4)
                Text(if (reading == null) "—" else reading.value.take(256) + point.unit, style = MiuixTheme.textStyles.title2)
                Text(readingStatus(reading, point, now), style = MiuixTheme.textStyles.body2)
                Text(config.linkLabel(point, links), style = MiuixTheme.textStyles.body2)
                if (command != null) Text("指令：${commandLabel(command)}", color = MiuixTheme.colorScheme.primary)
            }
        }
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (actions.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((label, preset) in actions) {
                            ChoicePill(label = label, selected = value == preset, onClick = { value = preset })
                        }
                    }
                }
                AppTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = "指令值",
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!connected && active) {
                    Text(
                        "等待服务连接后才能发送。未连接时不会排队或自动发送。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                AppButton(
                    enabled = connected && command != Command.SENDING && value.isNotEmpty(),
                    onClick = { send(value) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text("确认发送") }
            }
        }
    }
}

private fun Point.presets(protocol: Protocol): List<Pair<String, String>> =
    buildList {
        if (protocol == Protocol.HA) {
            when (commandTopic.ifBlank { topic }.substringBefore('.')) {
                "button", "input_button" -> {
                    add("点动" to "press")
                }

                "cover" -> {
                    add("开" to "open")
                    add("停" to "stop")
                    add("关" to "close")
                }

                "lock" -> {
                    add("上锁" to "lock")
                    add("解锁" to "unlock")
                }

                "switch", "light", "fan", "input_boolean", "automation", "script", "siren", "humidifier" -> {
                    add("开" to "on")
                    add("关" to "off")
                }
            }
        } else {
            add("开" to onValue)
            add("关" to offValue)
            if (protocol == Protocol.MQTT && buttonValue != onValue && buttonValue != offValue) add("点动" to buttonValue)
        }
        options.take(12).forEach { add(it to it) }
    }
