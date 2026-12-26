package compose.iot.ui.v2

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import compose.iot.core.Hub
import compose.iot.core.LogEntry
import compose.iot.core.Source
import compose.iot.core.validTopic
import compose.iot.ui.components.*
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppTextField
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Keep drafts in this source's composition, never in preferences or saved instance state.
internal class PublishDraft(
    source: Source,
) {
    var topic by mutableStateOf("")
    var payload by mutableStateOf("")
    var qos by mutableIntStateOf(source.qos)
    var retain by mutableStateOf(source.retain)
}

@Composable
internal fun PublishEditor(
    hub: Hub,
    source: Source,
    connected: Boolean,
    draft: PublishDraft,
) {
    var confirm by remember { mutableStateOf(false) }
    val valid = remember(draft.topic) { validTopic(draft.topic) }
    val invalid = draft.topic.isNotEmpty() && !valid
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppTextField(
                    value = draft.topic,
                    onValueChange = { draft.topic = it },
                    label = "发布 Topic",
                    modifier = Modifier.fillMaxWidth().semantics { if (invalid) error("发布主题无效") },
                    singleLine = true,
                )
                DeviceHint(if (invalid) "发布主题无效，请检查格式，不能包含 + 或 #。" else "发布主题不能包含 + 或 #。", error = invalid)
                AppTextField(
                    value = draft.payload,
                    onValueChange = { draft.payload = it },
                    label = "消息内容（UTF-8）",
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 8,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (q in 0..2) {
                        ChoicePill(label = "QoS $q", selected = draft.qos == q, onClick = { draft.qos = q })
                    }
                }
            }
        }
        ConnectionSwitchCard(
            title = "保留消息（Retain）",
            description = "服务器将向后续订阅者发送这条消息。保留空消息会清除该主题的保留值。",
            checked = draft.retain,
            onCheckedChange = { draft.retain = it },
        )
        AppButton(
            onClick = { confirm = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = valid && connected,
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) { Text("发送消息") }
        if (!connected) DeviceHint("请先连接 MQTT 服务。", error = true)
        DeviceHint("发送后请在消息监视中检查设备回报。遗嘱消息可在编辑数据源时设置。")
    }
    if (confirm) {
        ActionDialog(
            title = "确认发送 MQTT 消息？",
            onDismiss = { confirm = false },
            confirmText = "确认发送",
            confirmEnabled = valid && connected,
            cancelText = "取消",
            destructive = draft.retain && draft.payload.isEmpty(),
            onConfirm = {
                confirm = false
                hub.publish(source.id, draft.topic, draft.payload, draft.qos, draft.retain)
            },
        ) {
            DeviceHint("${source.name} · QoS ${draft.qos}")
            Text(draft.topic, style = MiuixTheme.textStyles.headline2)
            when {
                draft.retain && draft.payload.isEmpty() -> DeviceHint("将清除该主题的保留消息！", error = true)
                draft.retain -> DeviceHint("将替换该主题的保留消息。", error = true)
                else -> DeviceHint("不保留消息。")
            }
            Text(draft.payload.ifEmpty { "（空消息）" }, fontFamily = FontFamily.Monospace)
            if (!connected) DeviceHint("请先连接 MQTT 服务。", error = true)
        }
    }
}

internal fun formatMessage(text: String): String? {
    // Change whitespace only: serializing parsed numbers can round large device IDs.
    val output = StringBuilder(text.length)
    var quoted = false
    var escaped = false
    var depth = 0

    fun indent() {
        output.append('\n')
        repeat(depth) { output.append("  ") }
    }
    for (c in text) {
        if (quoted) {
            output.append(c)
            if (!escaped && c == '"') quoted = false
            escaped = !escaped && c == '\\'
            continue
        }
        when (c) {
            '"' -> {
                quoted = true
                output.append(c)
            }

            '[', '{' -> {
                if (++depth > 64) return null
                output.append(c)
                indent()
            }

            ']', '}' -> {
                if (--depth < 0) return null
                indent()
                output.append(c)
            }

            ',' -> {
                output.append(c)
                indent()
            }

            ':' -> {
                output.append(": ")
            }

            else -> {
                if (!c.isWhitespace()) output.append(c)
            }
        }
    }
    if (quoted || depth != 0) return null
    return try {
        if (Json.parseToJsonElement(text) is JsonPrimitive) text.trim() else output.toString()
    } catch (_: SerializationException) {
        null
    }
}

@Composable
internal fun MessageDialog(
    hub: Hub,
    entry: LogEntry,
    close: () -> Unit,
) {
    val context = LocalContext.current
    var pretty by remember(entry) { mutableStateOf(false) }
    val formatted = remember(entry, pretty) { if (pretty) formatMessage(entry.text) else null }
    val body = formatted ?: entry.text

    fun copy(value: String) {
        val clip = ClipData.newPlainText("AIoT", value)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < 33) hub.notify("已复制")
    }
    ActionDialog(title = "${entry.kind}详情", onDismiss = close, confirmText = "关闭") {
        DeviceHint("记录已脱敏，过长的内容可能被截断。")
        if (entry.topic.isNotEmpty()) {
            SelectionContainer { Text(entry.topic, style = MiuixTheme.textStyles.headline2) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (entry.topic.isNotEmpty()) LinkButton("复制 Topic", onClick = { copy(entry.topic) })
            LinkButton("复制内容", onClick = { copy(body) })
            if (entry.kind != "诊断") {
                LinkButton(if (pretty) "显示原文" else "格式化 JSON", onClick = { pretty = !pretty })
            }
        }
        if (pretty && formatted == null) {
            DeviceHint("不是完整的 JSON 或嵌套过深，已显示原文。", error = true)
        }
        SelectionContainer {
            Text(body.ifEmpty { "（空消息）" }, fontFamily = FontFamily.Monospace, style = MiuixTheme.textStyles.body2)
        }
    }
}
