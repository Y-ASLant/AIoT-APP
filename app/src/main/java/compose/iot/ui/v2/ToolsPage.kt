package compose.iot.ui.v2

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.R
import compose.iot.core.Hub
import compose.iot.core.Link
import compose.iot.core.LogEntry
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.validFilter
import compose.iot.ui.components.*
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppEntry
import compose.iot.ui.design.AppTabs
import compose.iot.ui.design.AppTextField
import compose.iot.ui.theme.page.SettingsHeading
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class Tool(
    val title: String,
) {
    MONITOR("消息监视"),
    TOPICS("Topic 树"),
    SEND("发消息"),
    DIAGNOSTICS("连接诊断"),
}

private val toolTitles = Tool.entries.map { it.title }
private val messageKinds = listOf("", "收到", "发送")

@Composable
fun ToolsPage(
    hub: Hub,
    bottomSpace: Dp,
    onDevices: () -> Unit,
    onVideo: () -> Unit,
) {
    val config by hub.config.collectAsStateWithLifecycle()
    val links by hub.links.collectAsStateWithLifecycle()
    val sources = config.sources
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    val source = sources.firstOrNull { it.id == sourceId } ?: sources.firstOrNull { it.protocol == Protocol.MQTT } ?: sources.firstOrNull()
    key(source?.id, source?.protocol) {
        val mqtt = source?.protocol == Protocol.MQTT
        val link = source?.let { links[it.id] } ?: Link.DISABLED
        val publishDraft = remember { source?.let(::PublishDraft) }
        var tool by rememberSaveable { mutableStateOf(if (mqtt) Tool.MONITOR else Tool.DIAGNOSTICS) }
        var subscribed by rememberSaveable { mutableStateOf<String?>(null) }
        var draft by rememberSaveable { mutableStateOf("") }
        var topic by rememberSaveable { mutableStateOf("") }
        var parent by rememberSaveable { mutableStateOf<String?>(null) }
        var kind by rememberSaveable { mutableStateOf("") }
        var search by remember { mutableStateOf("") }
        var diagnosticSearch by remember { mutableStateOf("") }
        var paused by remember { mutableStateOf<List<LogEntry>?>(null) }
        var selected by remember { mutableStateOf<LogEntry?>(null) }
        val formatter = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault()) }

        // Only the extra subscription belongs to this page. Pausing and switching tools are
        // local display operations; neither should disturb the connection or history collection.
        if (source != null && mqtt && source.enabled && subscribed != null) {
            DisposableEffect(hub, source.id) {
                onDispose { hub.monitor(source.id, null) }
            }
            LaunchedEffect(hub, source.id, subscribed) { hub.monitor(source.id, subscribed) }
        }
        val monitoring = tool == Tool.MONITOR || tool == Tool.TOPICS
        val entries =
            when {
                source == null || tool == Tool.SEND -> {
                    emptyList()
                }

                monitoring && paused != null -> {
                    paused.orEmpty()
                }

                else -> {
                    val logs by hub.logs.collectAsStateWithLifecycle()
                    remember(logs, source.id) { logs.filter { it.sourceId == source.id } }
                }
            }
        val topicValid = remember(topic) { topic.isEmpty() || validFilter(topic) }
        val visible =
            remember(entries, tool, topic, kind, search, diagnosticSearch) {
                when (tool) {
                    Tool.DIAGNOSTICS -> {
                        entries.filter { it.kind == "诊断" && it.containsText(diagnosticSearch) }
                    }

                    Tool.MONITOR -> {
                        if (topicValid) {
                            entries.filter {
                                it.kind != "诊断" && (kind.isEmpty() || kind == it.kind) && matchesTopic(topic, it.topic) && it.containsText(search)
                            }
                        } else {
                            emptyList()
                        }
                    }

                    else -> {
                        emptyList()
                    }
                }
            }
        val branches = remember(tool, entries, parent) { if (tool == Tool.TOPICS) receivedTopics(entries, parent) else emptyList() }
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomSpace + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "video") {
                AppCard(Modifier.fillMaxWidth()) {
                    AppEntry("视频流", "配置与查看 WebSocket 实时画面", R.drawable.videocam, onVideo)
                }
            }
            item(key = "connection-tools") { SettingsHeading("通信调试") }
            if (source == null) {
                item(key = "diagnostics") {
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("消息监视与连接诊断", style = MiuixTheme.textStyles.headline1)
                            DeviceHint("连接 MQTT 后可查看主题树、监视和发送消息。接入 Home Assistant 后可查看连接记录。")
                            AppButton(onClick = onDevices, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColorsPrimary()) {
                                Text("接入设备")
                            }
                        }
                    }
                }
                return@LazyColumn
            }
            item(key = "source") { SourcePicker(sources, source, link) { sourceId = it } }
            if (mqtt) {
                item(key = "tools") {
                    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    AppTabs(
                        tabs = toolTitles,
                        selectedTabIndex = tool.ordinal,
                        onTabSelected = { tool = Tool.entries[it] },
                        minWidth = 72.dp * scale,
                        height = 22.dp + 24.dp * scale,
                    )
                }
            }
            if (monitoring) {
                item(key = "pause") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppButton(onClick = { paused = if (paused == null) entries else null }) {
                            Text(if (paused == null) "暂停监视" else "恢复实时")
                        }
                        DeviceHint(if (paused == null) "显示最近的消息" else "已暂停显示，采集不受影响")
                    }
                }
            }
            when (tool) {
                Tool.SEND -> {
                    item(key = "publish") { PublishEditor(hub, source, link == Link.CONNECTED, requireNotNull(publishDraft)) }
                }

                Tool.DIAGNOSTICS -> {
                    item(key = "diagnostics") {
                        AppCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("连接诊断", Modifier.semantics { heading() }, style = MiuixTheme.textStyles.headline1)
                                AppTextField(
                                    value = diagnosticSearch,
                                    onValueChange = { diagnosticSearch = it },
                                    label = "搜索诊断记录",
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                )
                            }
                        }
                    }
                }

                Tool.MONITOR -> {
                    item(key = "subscription") {
                        MonitorSubscription(source.enabled, subscribed, draft, { draft = it }) { subscribed = it }
                    }
                    item(key = "filters") {
                        AppCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                TopicFilter("本地 Topic 筛选（支持 +、#）", topic, { topic = it }, topicValid)
                                AppTextField(
                                    value = search,
                                    onValueChange = { search = it },
                                    label = "搜索 Topic 或消息内容",
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    messageKinds.forEach { choice ->
                                        ChoicePill(label = choice.ifEmpty { "全部" }, selected = kind == choice, onClick = { kind = choice })
                                    }
                                    LinkButton("重置筛选", onClick = {
                                        topic = ""
                                        search = ""
                                        kind = ""
                                    })
                                }
                            }
                        }
                    }
                }

                Tool.TOPICS -> {
                    item(key = "path") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DeviceHint("按当前缓冲区收到的消息分层统计，不含仅发送的主题。")
                            val path = parent
                            if (path != null) {
                                Text("当前路径：$path/", style = MiuixTheme.textStyles.headline2)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LinkButton("上一级", onClick = { parent = if ('/' in path) path.substringBeforeLast('/') else null })
                                    LinkButton("根目录", onClick = { parent = null })
                                }
                            }
                            if (branches.isEmpty()) DeviceHint("本层暂无收到的消息")
                        }
                    }
                    items(branches, key = { "topic:${it.path}" }, contentType = { "topic" }) { branch ->
                        TopicRow(branch, { parent = branch.path }) {
                            topic = branch.path
                            search = ""
                            kind = "收到"
                            tool = Tool.MONITOR
                        }
                    }
                }
            }
            if (tool == Tool.MONITOR || tool == Tool.DIAGNOSTICS) {
                item(key = "count") {
                    SmallTitle(
                        text = if (visible.isEmpty()) "暂无匹配的记录" else "${visible.size} 条记录 · 点击查看和复制",
                        modifier = Modifier.semantics { heading() },
                        insideMargin = PaddingValues(horizontal = 4.dp),
                    )
                }
                // The buffer may contain identical messages in the same millisecond.
                items(visible, contentType = { "log" }) { entry ->
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        showIndication = true,
                        onClick = { selected = entry },
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "${entry.kind} · ${formatter.format(Instant.ofEpochMilli(entry.time))}",
                                color = MiuixTheme.colorScheme.primary,
                                style = MiuixTheme.textStyles.footnote1,
                            )
                            if (entry.topic.isNotEmpty()) {
                                Text(entry.topic, style = MiuixTheme.textStyles.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(entry.text.ifEmpty { "（空消息）" }, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MiuixTheme.textStyles.body2)
                        }
                    }
                }
            }
        }
        selected?.let { MessageDialog(hub, it) { selected = null } }
    }
}

private fun LogEntry.containsText(search: String) = search.isEmpty() || topic.contains(search, ignoreCase = true) || text.contains(search, ignoreCase = true)

@Composable
private fun SourcePicker(
    sources: List<Source>,
    selected: Source,
    link: Link,
    choose: (String) -> Unit,
) {
    val choices =
        remember(sources) {
            sources.map { source ->
                val address =
                    Uri
                        .parse(source.url)
                        .authority
                        .orEmpty()
                        .substringAfterLast('@')
                "${source.name} · ${source.protocol}\n$address"
            }
        }
    val state =
        when (link) {
            Link.CONNECTED -> "服务已连接"
            Link.CONNECTING -> "正在连接服务"
            Link.RETRYING -> "连接失败，正在重试"
            Link.DISABLED -> if (selected.enabled) "服务未连接" else "已停用，请在设备页启用"
        }
    AppCard(Modifier.fillMaxWidth()) {
        OptionPicker(
            label = "数据源",
            value = choices[sources.indexOf(selected)],
            choices = choices,
            framed = false,
        ) { choose(sources[it].id) }
        Text(
            state,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            style = MiuixTheme.textStyles.footnote1,
            color =
                when (link) {
                    Link.CONNECTED -> MiuixTheme.colorScheme.primary
                    Link.RETRYING -> MiuixTheme.colorScheme.error
                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
        )
    }
}

@Composable
private fun TopicFilter(
    label: String,
    value: String,
    change: (String) -> Unit,
    valid: Boolean,
) {
    val invalid = value.isNotEmpty() && !valid
    AppTextField(
        value = value,
        onValueChange = change,
        label = label,
        modifier = Modifier.fillMaxWidth().semantics { if (invalid) error("Topic 筛选格式无效") },
        singleLine = true,
    )
    if (invalid) DeviceHint("Topic 格式无效。+ 和 # 必须独占一层，# 只能用于最后一层。", error = true)
}

@Composable
private fun MonitorSubscription(
    enabled: Boolean,
    active: String?,
    draft: String,
    change: (String) -> Unit,
    subscribe: (String?) -> Unit,
) {
    val valid = remember(draft) { validFilter(draft) }
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopicFilter("额外订阅", draft, change, valid)
            DeviceHint(
                if (active == null) {
                    "默认监视已有订阅。额外订阅（如 room/+/state）仅在工具页有效。"
                } else {
                    "额外订阅请求：$active · 离开工具页自动取消"
                },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                AppButton(
                    onClick = { subscribe(draft) },
                    enabled = enabled && valid && active != draft,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text(if (active == null) "订阅" else "替换订阅") }
                if (active != null) LinkButton("取消额外订阅", onClick = { subscribe(null) })
            }
        }
    }
}

@Composable
private fun TopicRow(
    branch: TopicNode,
    enter: () -> Unit,
    inspect: () -> Unit,
) {
    AppCard(Modifier.fillMaxWidth()) {
        BasicComponent(
            title = branch.path.substringAfterLast('/').ifEmpty { "（空层级）" },
            summary = "含子层 ${branch.received} 条 · 本层 ${branch.exact} 条",
            bottomAction = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (branch.exact > 0) LinkButton("查看消息", onClick = inspect)
                    if (branch.received > branch.exact) LinkButton("展开子层", onClick = enter)
                }
            },
        )
    }
}
