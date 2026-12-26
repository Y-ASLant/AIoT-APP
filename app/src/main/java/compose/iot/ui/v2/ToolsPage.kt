package compose.iot.ui.v2

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.Hub
import compose.iot.core.Link
import compose.iot.core.LogEntry
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.validFilter
import compose.iot.ui.components.*
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppEntry
import compose.iot.ui.design.AppTabs
import compose.iot.ui.design.AppTextField
import compose.iot.ui.design.EntryIcon
import compose.iot.ui.design.SectionHeading
import compose.iot.ui.design.StatusDot
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class Tool(
    val title: String,
) {
    MONITOR("消息"),
    TOPICS("Topic 树"),
    SEND("发布"),
    DIAGNOSTICS("诊断"),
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
    val sources = config.sources
    val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomSpace + 16.dp)
    if (sources.isEmpty()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "video") { VideoEntry(onVideo) }
            item(key = "connection-tools") { SectionHeading("通信调试") }
            item(key = "connect") {
                AppCard(Modifier.fillMaxWidth()) {
                    AppEntry("接入数据源", "连接后可监视消息、排查故障", MiuixIcons.Link, onDevices)
                }
            }
        }
        return
    }

    val links by hub.links.collectAsStateWithLifecycle()
    // Pick once. A reconnect must not change the target of a draft or a subscription.
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    val source =
        remember(sources, sourceId) {
            sources.firstOrNull { it.id == sourceId }
                ?: sources.firstOrNull { it.protocol == Protocol.MQTT && links[it.id] == Link.CONNECTED }
                ?: sources.firstOrNull { links[it.id] == Link.CONNECTED }
                ?: sources.firstOrNull { it.enabled && it.protocol == Protocol.MQTT }
                ?: sources.firstOrNull { it.enabled }
                ?: sources.first()
        }
    LaunchedEffect(source.id) { sourceId = source.id }
    key(source.id, source.protocol, source.url) {
        val mqtt = source.protocol == Protocol.MQTT
        val link = links[source.id] ?: Link.DISABLED
        var tool by rememberSaveable {
            mutableStateOf(if (mqtt && source.enabled && link != Link.RETRYING) Tool.MONITOR else Tool.DIAGNOSTICS)
        }
        val publishDraft = remember { if (mqtt) PublishDraft(source) else null }
        var subscribed by remember(source.enabled) { mutableStateOf<String?>(null) }
        var editingSubscription by remember(source.enabled) { mutableStateOf(false) }
        var draft by remember { mutableStateOf("") }
        var topic by remember { mutableStateOf("") }
        var parent by remember { mutableStateOf<String?>(null) }
        var kind by rememberSaveable { mutableStateOf("") }
        var filtersOpen by rememberSaveable { mutableStateOf(false) }
        var search by remember { mutableStateOf("") }
        var diagnosticSearch by remember { mutableStateOf("") }
        var paused by remember { mutableStateOf<List<LogEntry>?>(null) }
        var selected by remember { mutableStateOf<LogEntry?>(null) }
        val listState = rememberLazyListState()
        val formatter = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault()) }

        // This page owns only the extra subscription; pausing freezes the display, not collection.
        if (mqtt && source.enabled && subscribed != null) {
            DisposableEffect(hub, source.id) {
                onDispose { hub.monitor(source.id, null) }
            }
            LaunchedEffect(hub, source.id, subscribed) { hub.monitor(source.id, subscribed) }
        }
        val monitoring = tool == Tool.MONITOR || tool == Tool.TOPICS
        val entries =
            when {
                tool == Tool.SEND -> {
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
                when {
                    tool == Tool.DIAGNOSTICS -> {
                        entries.filter { it.kind == "诊断" && it.containsText(diagnosticSearch) }
                    }

                    tool == Tool.MONITOR && topicValid -> {
                        entries.filter {
                            it.kind != "诊断" && (kind.isEmpty() || kind == it.kind) && matchesTopic(topic, it.topic) && it.containsText(search)
                        }
                    }

                    else -> {
                        emptyList()
                    }
                }
            }
        val branches = remember(tool, entries, parent) { if (tool == Tool.TOPICS) receivedTopics(entries, parent) else emptyList() }
        val filtered = topic.isNotEmpty() || kind.isNotEmpty()
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            state = listState,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "video") { VideoEntry(onVideo) }
            item(key = "connection-tools") { SectionHeading(if (mqtt) "通信调试" else "连接诊断") }
            item(key = "source") { SourcePicker(sources, source, link, onDevices) { sourceId = it } }
            if (mqtt) {
                item(key = "tools") {
                    AppTabs(
                        tabs = toolTitles,
                        selectedTabIndex = tool.ordinal,
                        onTabSelected = { tool = Tool.entries[it] },
                        minWidth = 72.dp * LocalDensity.current.fontScale.coerceAtLeast(1f),
                    )
                }
            }
            if (monitoring) {
                item(key = "monitor-controls") {
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                LinkButton(if (paused == null) "暂停显示" else "恢复实时", onClick = { paused = if (paused == null) entries else null })
                                if (tool == Tool.MONITOR) {
                                    LinkButton(
                                        if (subscribed == null) "额外订阅" else "管理订阅",
                                        onClick = { editingSubscription = true },
                                        enabled = source.enabled,
                                    )
                                    LinkButton(
                                        when {
                                            filtersOpen -> "收起筛选"
                                            filtered -> "已筛选"
                                            else -> "筛选"
                                        },
                                        onClick = { filtersOpen = !filtersOpen },
                                    )
                                } else {
                                    DeviceHint("仅统计收到的消息")
                                }
                            }
                            if (paused != null) DeviceHint("已暂停显示，仍在采集")
                            if (tool == Tool.MONITOR) {
                                subscribed?.let { DeviceHint("额外订阅请求：$it") }
                                SearchField("搜索 Topic 或内容", search) { search = it }
                                if (filtersOpen) {
                                    TopicFilter("本地 Topic（支持 +、#）", topic, { topic = it }, topicValid)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        itemVerticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        messageKinds.forEach { choice ->
                                            ChoicePill(label = choice.ifEmpty { "全部" }, selected = kind == choice, onClick = { kind = choice })
                                        }
                                        LinkButton("重置", onClick = {
                                            topic = ""
                                            search = ""
                                            kind = ""
                                        })
                                    }
                                } else if (filtered) {
                                    val filter =
                                        when {
                                            topic.isEmpty() -> kind
                                            kind.isEmpty() -> topic
                                            else -> "$kind · $topic"
                                        }
                                    DeviceHint(filter, error = !topicValid)
                                }
                            }
                        }
                    }
                }
            }
            when (tool) {
                Tool.SEND -> {
                    item(key = "publish") {
                        PublishEditor(hub, source, source.enabled && link == Link.CONNECTED, requireNotNull(publishDraft))
                    }
                }

                Tool.DIAGNOSTICS -> {
                    item(key = "diagnostics") {
                        SearchField("搜索诊断记录", diagnosticSearch) { diagnosticSearch = it }
                    }
                }

                Tool.TOPICS -> {
                    val path = parent
                    if (path != null) {
                        item(key = "path") {
                            Text("$path/", style = MiuixTheme.textStyles.headline2)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LinkButton("上一级", onClick = { parent = if ('/' in path) path.substringBeforeLast('/') else null })
                                LinkButton("根目录", onClick = { parent = null })
                            }
                        }
                    }
                    if (branches.isEmpty()) item(key = "empty-topics") { DeviceHint("本层暂无收到的消息") }
                    items(branches, key = { "topic:${it.path}" }, contentType = { "topic" }) { branch ->
                        TopicRow(branch, {
                            parent = branch.path
                            listState.requestScrollToItem(0)
                        }) {
                            topic = branch.path
                            search = ""
                            kind = "收到"
                            filtersOpen = true
                            tool = Tool.MONITOR
                            listState.requestScrollToItem(0)
                        }
                    }
                }

                Tool.MONITOR -> {}
            }
            if (tool == Tool.MONITOR || tool == Tool.DIAGNOSTICS) {
                item(key = "count") {
                    val label =
                        when {
                            visible.isNotEmpty() -> "${visible.size} 条${if (tool == Tool.MONITOR) "消息" else "诊断记录"}"
                            tool == Tool.DIAGNOSTICS -> if (diagnosticSearch.isEmpty()) "暂无诊断记录" else "没有匹配的诊断记录"
                            !topicValid -> "请检查 Topic 筛选条件"
                            filtered || search.isNotEmpty() -> "没有匹配的消息"
                            else -> "暂无消息"
                        }
                    SectionHeading(label)
                }
                // The buffer can contain identical messages in the same millisecond.
                items(visible, contentType = { "log" }) { entry ->
                    AppCard(modifier = Modifier.fillMaxWidth(), onClick = { selected = entry }) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(entry.kind, color = MiuixTheme.colorScheme.primary, style = MiuixTheme.textStyles.footnote1)
                                Text(
                                    remember(entry.time, formatter) { formatter.format(Instant.ofEpochMilli(entry.time)) },
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.footnote1,
                                )
                            }
                            if (entry.topic.isNotEmpty()) {
                                Text(entry.topic, style = MiuixTheme.textStyles.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(entry.text.ifEmpty { "（空消息）" }, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MiuixTheme.textStyles.body2)
                        }
                    }
                }
            }
        }
        if (editingSubscription) {
            MonitorSubscription(source.enabled, subscribed, draft, { draft = it }, { editingSubscription = false }) {
                subscribed = it
                editingSubscription = false
            }
        }
        selected?.let { MessageDialog(hub, it) { selected = null } }
    }
}

@Composable
private fun VideoEntry(onVideo: () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        AppEntry("视频流", "通过 WebSocket 独立连接", MiuixIcons.ScreenMirroring, onVideo)
    }
}

private fun LogEntry.containsText(search: String) = search.isEmpty() || topic.contains(search, ignoreCase = true) || text.contains(search, ignoreCase = true)

@Composable
private fun SourcePicker(
    sources: List<Source>,
    selected: Source,
    link: Link,
    onDevices: () -> Unit,
    choose: (String) -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val colors = MiuixTheme.colorScheme
    val state =
        when (link) {
            Link.CONNECTED -> "已连接"
            Link.CONNECTING -> "连接中"
            Link.RETRYING -> "连接失败，正在重试"
            Link.DISABLED -> if (selected.enabled) "未连接" else "已停用"
        }
    val tint =
        when (link) {
            Link.CONNECTED -> colors.primary
            Link.RETRYING -> colors.error
            else -> colors.onSurfaceVariantSummary
        }
    val endpoint = remember(selected.url) { selected.monitorAddress() }
    val summary = "${selected.protocolLabel()} · $state · $endpoint"
    val start: @Composable () -> Unit = { StatusDot(tint, Modifier.padding(end = 4.dp)) }
    AppCard(Modifier.fillMaxWidth()) {
        if (sources.size > 1) {
            AppArrowPreference(title = selected.name, summary = summary, startAction = start, onClick = { choosing = true })
        } else {
            BasicComponent(
                title = selected.name,
                summary = summary,
                startAction = start,
                endActions = { LinkButton("管理", onClick = onDevices) },
                insideMargin = PaddingValues(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            )
        }
    }
    if (choosing) {
        ChoiceSheet(
            title = "选择数据源",
            choices = remember(sources) { sources.map { it.name } },
            selectedIndex = sources.indexOf(selected),
            onDismiss = { choosing = false },
            onSelect = {
                choosing = false
                choose(sources[it].id)
            },
            summary = { index ->
                val source = sources[index]
                "${source.protocolLabel()} · ${source.monitorAddress()}"
            },
            footer = {
                LinkButton("管理数据源", onClick = {
                    choosing = false
                    onDevices()
                })
            },
        )
    }
}

private fun Source.protocolLabel() = if (protocol == Protocol.MQTT) "MQTT" else "Home Assistant"

private fun Source.monitorAddress() =
    Uri
        .parse(url)
        .authority
        .orEmpty()
        .substringAfterLast('@')

@Composable
private fun SearchField(
    label: String,
    value: String,
    change: (String) -> Unit,
) {
    val clear: @Composable () -> Unit = {
        IconButton(onClick = { change("") }, modifier = Modifier.size(48.dp)) { Icon(MiuixIcons.Close, "清空搜索") }
    }
    AppTextField(
        value = value,
        onValueChange = change,
        label = label,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        leadingIcon = { Icon(MiuixIcons.Search, null, Modifier.padding(start = 12.dp).size(20.dp)) },
        trailingIcon = if (value.isEmpty()) null else clear,
    )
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
    if (invalid) DeviceHint("+ 和 # 必须独占一层，# 只能用于最后一层。", error = true)
}

@Composable
private fun MonitorSubscription(
    enabled: Boolean,
    active: String?,
    draft: String,
    change: (String) -> Unit,
    close: () -> Unit,
    subscribe: (String?) -> Unit,
) {
    val valid = remember(draft) { validFilter(draft) }
    ActionDialog(
        title = "额外订阅",
        onDismiss = close,
        confirmText = if (active == null) "订阅" else "替换订阅",
        confirmEnabled = enabled && valid && active != draft,
        cancelText = "返回",
        onConfirm = { subscribe(draft) },
    ) {
        DeviceHint("仅在工具页有效，不影响原有订阅。")
        TopicFilter("Topic（支持 +、#）", draft, change, valid)
        if (active != null) {
            DeviceHint("当前请求：$active")
            LinkButton("取消额外订阅", onClick = { subscribe(null) })
        }
    }
}

@Composable
private fun TopicRow(
    branch: TopicNode,
    enter: () -> Unit,
    inspect: () -> Unit,
) {
    val hasChildren = branch.received > branch.exact
    AppCard(Modifier.fillMaxWidth()) {
        AppArrowPreference(
            title = branch.path.substringAfterLast('/').ifEmpty { "（空层级）" },
            summary = if (hasChildren) "含子层 ${branch.received} 条 · 本层 ${branch.exact} 条" else "查看 ${branch.exact} 条消息",
            startAction = { EntryIcon(if (hasChildren) MiuixIcons.Folder else MiuixIcons.Messages) },
            onClick = if (hasChildren) enter else inspect,
        )
        if (hasChildren && branch.exact > 0) LinkButton("查看本层消息", onClick = inspect, modifier = Modifier.padding(start = 8.dp))
    }
}
