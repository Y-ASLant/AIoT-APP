package compose.iot.core.transfer

import compose.iot.core.Board
import compose.iot.core.Control
import compose.iot.core.Device
import compose.iot.core.Point
import compose.iot.core.Protocol
import compose.iot.core.Rule
import compose.iot.core.RuleType
import compose.iot.core.Source
import compose.iot.core.Workspace
import compose.iot.core.removeRetiredSources
import compose.iot.core.validEntityId
import compose.iot.core.validateEndpoint
import compose.iot.core.validatePoint
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.net.URISyntaxException
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

private const val FORMAT = "aiot-config"
private const val VERSION = 1
private const val MAX_BYTES = 1024 * 1024
private const val QR_PREFIX = "AIOT1:"
private const val QR_LIMIT = 2000
private val schemes = setOf("http", "https", "tcp", "ssl")

internal class TransferIssue(
    message: String,
) : IllegalArgumentException(message)

internal fun ensureTransfer(
    condition: Boolean,
    message: String,
) {
    if (!condition) throw TransferIssue(message)
}

// Deliberate allowlist: no client ID, connection state, credentials or last will on the wire.
@Serializable
internal data class SourceSpec(
    val id: String,
    val name: String,
    val protocol: Protocol,
    val url: String = "",
    val pollSeconds: Int = 5,
    val qos: Int = 0,
    val retain: Boolean = false,
    val group: String = "",
) {
    fun newSource(address: String): Source =
        Source(
            name = name,
            protocol = protocol,
            url = address,
            enabled = false,
            pollSeconds = pollSeconds,
            qos = qos,
            retain = retain,
            group = group,
        )
}

@Serializable
internal data class HistoryPolicy(
    val days: Int,
    val limit: Int,
)

@Serializable
internal data class TransferFile(
    val format: String,
    val version: Int,
    val template: Boolean,
    val sources: List<SourceSpec>,
    val devices: List<Device>,
    val points: List<Point>,
    val boards: List<Board>,
    val rules: List<Rule> = emptyList(),
    val policy: HistoryPolicy? = null,
)

// A path can itself contain a token. Never copy it, user-info, queries or fragments.
internal fun origin(url: String): String? =
    try {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase()
        if (uri.host == null || scheme !in schemes) {
            null
        } else {
            "$scheme://${uri.host}" + if (uri.port == -1) "" else ":${uri.port}"
        }
    } catch (_: URISyntaxException) {
        null
    }

internal fun exportConfig(
    config: Workspace,
    boardId: String?,
): ByteArray {
    val board = boardId?.let { id -> config.boards.singleOrNull { it.id == id } ?: throw TransferIssue("所选面板已不存在") }
    val pointIds = board?.tiles?.mapTo(hashSetOf()) { it.pointId }
    val points = if (pointIds == null) config.points else config.points.filter { it.id in pointIds }
    val deviceIds = if (board == null) null else points.mapTo(hashSetOf()) { it.deviceId }
    val devices = if (deviceIds == null) config.devices else config.devices.filter { it.id in deviceIds }
    val sourceIds = if (board == null) null else devices.mapTo(hashSetOf()) { it.sourceId }
    val sources =
        config.sources.mapNotNull { source ->
            if (sourceIds != null && source.id !in sourceIds) return@mapNotNull null
            val address =
                if (board == null) {
                    origin(source.url) ?: throw TransferIssue("数据源地址无效，请检查后导出")
                } else {
                    ""
                }
            SourceSpec(source.id, source.name, source.protocol, address, source.pollSeconds, source.qos, source.retain, source.group)
        }
    val file =
        TransferFile(
            format = FORMAT,
            version = VERSION,
            template = board != null,
            sources = sources,
            devices = devices,
            points = points,
            boards = if (board == null) config.boards else listOf(board),
            rules = if (board == null) config.rules else emptyList(),
            policy = if (board == null) HistoryPolicy(config.historyDays, config.historyLimit) else null,
        )
    file.validate()
    val json = Json.encodeToString(file)
    checkStructure(json)
    return json.encodeToByteArray().also { checkSize(it.size) }
}

private fun checkSize(size: Int) = ensureTransfer(size <= MAX_BYTES, "配置文件超过 1 MiB，请按面板拆分")

internal fun readConfigBytes(input: InputStream): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) return out.toByteArray()
        ensureTransfer(count > 0, "无法读取配置")
        checkSize(out.size() + count)
        out.write(buffer, 0, count)
    }
}

// Bound nesting and collection allocations before invoking the JSON decoder on untrusted input.
private fun checkStructure(text: String) {
    checkSize(text.length)
    var quoted = false
    var escaped = false
    var depth = 0
    var containers = 0
    var commas = 0
    for (ch in text) {
        when {
            escaped -> escaped = false
            quoted && ch == '\\' -> escaped = true
            ch == '"' -> quoted = !quoted
            quoted -> continue
            ch == '{' || ch == '[' -> ensureTransfer(++depth <= 8 && ++containers <= 12000, "配置嵌套或对象过多")
            ch == '}' || ch == ']' -> ensureTransfer(--depth >= 0, "JSON 格式有误")
            ch == ',' -> ensureTransfer(++commas <= 100000, "配置项目过多")
        }
    }
}

internal fun decodeConfig(bytes: ByteArray): TransferFile {
    checkSize(bytes.size)
    val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    ensureTransfer(text.isNotBlank(), "配置文件为空")
    checkStructure(text)
    val cleanup = removeRetiredSources(text)
    val file =
        if (cleanup == null) {
            Json.decodeFromString<TransferFile>(text)
        } else {
            val restored = Json.decodeFromJsonElement<TransferFile>(cleanup.document)
            ensureTransfer(
                restored.sources.isNotEmpty() || restored.boards.any { it.tiles.isNotEmpty() },
                "旧配置中没有可导入的数据源或控件",
            )
            if (restored.boards.isEmpty() && !restored.template) {
                restored.copy(boards = listOf(Board(name = "首页")))
            } else {
                restored
            }
        }
    file.validate()
    return file
}

internal fun qrContent(bytes: ByteArray): String? {
    checkSize(bytes.size)
    val buffer = ByteArrayOutputStream()
    GZIPOutputStream(buffer).use { it.write(bytes) }
    if (buffer.size() > (QR_LIMIT - QR_PREFIX.length) / 4 * 3) return null
    return QR_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(buffer.toByteArray())
}

internal fun decodeQr(content: String): TransferFile {
    ensureTransfer(content.length <= QR_LIMIT && content.startsWith(QR_PREFIX), "不是支持的 AIoT 配置二维码")
    val bytes = Base64.getUrlDecoder().decode(content.substring(QR_PREFIX.length))
    ensureTransfer(bytes.isNotEmpty(), "配置二维码为空")
    return GZIPInputStream(ByteArrayInputStream(bytes)).use { decodeConfig(readConfigBytes(it)) }
}

// Free-form command values, options and labels can also contain pasted credentials.
private const val SECRET_KEY = """(?:password|passwd|pwd|token|secret|api[_-]?key|authorization|密码|令牌)"""
private val sensitiveField = Regex("(?i)$SECRET_KEY\\s*$")
private val sensitive =
    Regex(
        """(?i)://|//[^/\s]*@|$SECRET_KEY["']?\s*[:=]|\b(?:bearer|basic)\s+\S+|\beyJ[\w-]+\.[\w-]+\.[\w-]+""",
    )

private fun field(
    value: String,
    limit: Int = 256,
    required: Boolean = false,
    multiline: Boolean = false,
) {
    if (!required && value.isEmpty()) return
    ensureTransfer(value.length <= limit && (!required || value.isNotBlank()), "配置字段为空或过长")
    var expectingLow = false
    for (ch in value) {
        // JSON escapes may produce an unpaired surrogate even in an otherwise valid UTF-8 file.
        ensureTransfer(
            ch.isLowSurrogate() == expectingLow && ch !in '\u202A'..'\u202E' && ch !in '\u2066'..'\u2069' &&
                (!ch.isISOControl() || (multiline && ch in "\r\n\t")),
            "配置包含无效字符",
        )
        expectingLow = ch.isHighSurrogate()
    }
    ensureTransfer(!expectingLow, "配置包含无效字符")
    ensureTransfer(!sensitive.containsMatchIn(value), "配置文字、主题或指令疑似含链接或密钥，请移除后再分享")
}

private fun <T> List<T>.indexById(id: (T) -> String): Map<String, T> {
    val result = HashMap<String, T>(size)
    for (item in this) {
        val key = id(item)
        field(key, 128, required = true)
        ensureTransfer(result.put(key, item) == null, "配置包含重复标识")
    }
    return result
}

private fun TransferFile.validate() {
    ensureTransfer(format == FORMAT && version == VERSION, "不支持此配置格式或版本")
    ensureTransfer(
        sources.size <= 64 && devices.size <= 512 && points.size <= 2000 && boards.size in 1..128 &&
            boards.sumOf { it.tiles.size } <= 2500 && rules.size <= 1000,
        "面板为空或配置数量超出限制，请按面板拆分",
    )
    if (template) {
        ensureTransfer(boards.size == 1 && rules.isEmpty() && policy == null, "面板模板范围无效")
    } else {
        ensureTransfer(policy != null && policy.days in 1..3650 && policy.limit in 1..100000, "历史保留设置无效")
    }
    val sourceIndex = sources.indexById { it.id }
    val deviceIndex = devices.indexById { it.id }
    val pointIndex = points.indexById { it.id }
    boards.indexById { it.id }
    rules.indexById { it.id }
    for (source in sources) {
        field(source.name, required = true)
        field(source.group)
        ensureTransfer(!source.id.startsWith('@') && source.pollSeconds in 1..86400 && source.qos in 0..2, "数据源设置无效")
        if (template) {
            ensureTransfer(source.url.isEmpty(), "模板不可携带连接地址")
        } else {
            ensureTransfer(
                source.url.length <= 1024 && origin(source.url) == source.url && validateEndpoint(source.protocol, source.url) == null,
                "数据源地址无效或包含敏感信息",
            )
        }
    }
    for (device in devices) {
        field(device.name, required = true)
        field(device.group)
        ensureTransfer(device.sourceId in sourceIndex, "设备缺少数据源")
    }
    for (point in points) {
        val protocol = deviceIndex[point.deviceId]?.let { sourceIndex[it.sourceId]?.protocol } ?: throw TransferIssue("数据点缺少设备")
        point.validateFor(protocol)
    }
    val tileIds = hashSetOf<String>()
    for (board in boards) {
        field(board.name, required = true)
        for (tile in board.tiles) {
            field(tile.id, 128, required = true)
            field(tile.title)
            ensureTransfer(tileIds.add(tile.id) && tile.width in 1..2, "控件标识重复或宽度无效")
            val valid = if (tile.control == Control.VIDEO) tile.pointId.isEmpty() else tile.pointId in pointIndex
            ensureTransfer(valid, "控件与数据点的关联无效")
        }
    }
    for (rule in rules) {
        val validThreshold =
            when (rule.type) {
                RuleType.BATTERY -> rule.threshold in 0.0..100.0
                RuleType.OFFLINE -> rule.threshold in 1.0..31536000.0 && rule.threshold % 1.0 == 0.0
                else -> rule.threshold.isFinite()
            }
        ensureTransfer(rule.pointId in pointIndex && validThreshold && rule.cooldownSeconds in 0..31536000, "告警规则无效")
    }
    if (template) {
        ensureTransfer(
            boards.single().tiles.mapNotNullTo(hashSetOf()) { it.pointId.ifEmpty { null } } == pointIndex.keys &&
                points.mapTo(hashSetOf()) { it.deviceId } == deviceIndex.keys && devices.mapTo(hashSetOf()) { it.sourceId } == sourceIndex.keys,
            "模板包含面板未使用的配置",
        )
    }
}

private fun Point.validateFor(protocol: Protocol) {
    field(name, required = true)
    field(topic, 2048, required = true)
    field(path, 512)
    field(unit)
    field(commandTopic, 2048)
    field(commandField, 512)
    field(onValue, 4096, multiline = true)
    field(offValue, 4096, multiline = true)
    field(buttonValue, 4096, multiline = true)
    ensureTransfer(options.size <= 256, "选项过多")
    for (option in options) field(option, 1024)
    val valid =
        when (protocol) {
            Protocol.MQTT -> {
                !sensitiveField.containsMatchIn(commandField)
            }

            Protocol.HA -> {
                validEntityId(topic) && (commandTopic.isEmpty() || validEntityId(commandTopic)) && commandField.isEmpty()
            }
        }
    ensureTransfer(valid && validatePoint(this) == null, "数据点、指令或协议设置无效")
}
