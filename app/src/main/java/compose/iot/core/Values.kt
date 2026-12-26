package compose.iot.core

import at.asitplus.jsonpath.JsonPath
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val entityIdPattern = Regex("[a-z0-9_]+\\.[a-z0-9_]+")

fun validEntityId(id: String): Boolean = entityIdPattern.matches(id)

private fun validMqttString(value: String): Boolean = value.isNotBlank() && '\u0000' !in value && value.toByteArray().size <= 65535

fun validTopic(topic: String): Boolean = validMqttString(topic) && '#' !in topic && '+' !in topic

fun validFilter(filter: String): Boolean {
    if (!validMqttString(filter)) return false
    val parts = filter.split('/')
    return parts.withIndex().all { (i, part) ->
        when (part) {
            "#" -> i == parts.lastIndex
            "+" -> true
            else -> '#' !in part && '+' !in part
        }
    }
}

fun validateSource(source: Source): String? {
    if (source.id.isBlank() || source.id.startsWith('@') || source.name.isBlank()) return "请填写数据源名称"
    validateEndpoint(source.protocol, source.url)?.let { return it }
    if (source.protocol == Protocol.MQTT) {
        if (!validMqttString(source.clientId)) return "请填写客户端 ID"
        if (source.qos !in 0..2) return "QoS 范围为 0–2"
        if (source.willTopic.isNotEmpty() && !validTopic(source.willTopic)) return "遗嘱主题无效"
    } else if (source.pollSeconds !in 1..86400) {
        return "轮询间隔范围为 1–86400 秒"
    }
    return null
}

internal fun validateEndpoint(
    protocol: Protocol,
    address: String,
): String? {
    val uri =
        try {
            URI(address)
        } catch (_: java.net.URISyntaxException) {
            return "服务器地址格式错误"
        }
    if (uri.host.isNullOrBlank() || uri.userInfo != null || uri.query != null || uri.fragment != null) {
        return "地址需包含主机，不能包含凭据、查询参数或片段"
    }
    if (uri.port != -1 && uri.port !in 1..65535) return "端口范围为 1–65535"
    if (protocol == Protocol.MQTT) {
        if (uri.scheme !in listOf("tcp", "ssl") || uri.port == -1 || !uri.path.isNullOrEmpty()) {
            return "请填写 tcp://主机:端口 或 ssl://主机:端口"
        }
    } else if (uri.scheme !in listOf("http", "https")) {
        return "请使用 http:// 或 https://"
    }
    return null
}

fun validatePoint(point: Point): String? =
    with(point) {
        when {
            name.isBlank() -> "请填写数据点名称"
            !validTopic(topic) -> "请填写具体的状态主题或实体 ID"
            commandTopic.isNotEmpty() && !validTopic(commandTopic) -> "指令主题无效"
            !scale.isFinite() || scale == 0.0 || !offset.isFinite() -> "倍率必须非零，偏移量和倍率必须是有效数字"
            precision !in -1..10 -> "精度范围为 -1–10"
            !min.isFinite() || !max.isFinite() || min >= max -> "最大值必须大于最小值"
            !step.isFinite() || step <= 0f || (max - min) / step > 10000 -> "步长必须为正，最多 10000 步"
            staleSeconds !in 1..31536000 -> "数据有效期范围为 1–31536000 秒"
            path.length > 512 -> "解析路径过长"
            path.startsWith('$') && !validPath(path) -> "JSONPath 语法错误"
            else -> null
        }
    }

private fun validPath(path: String): Boolean =
    try {
        compiledPath(path)
        true
    } catch (_: IllegalArgumentException) {
        false
    }

// Reuse compiled expressions across packets; never cache payloads.
private val paths =
    object : LinkedHashMap<String, JsonPath>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JsonPath>): Boolean = size > 128
    }

private fun compiledPath(path: String): JsonPath =
    synchronized(paths) {
        require(path.length <= 512) { "解析路径过长" }
        paths.getOrPut(path) {
            try {
                JsonPath(path)
            } catch (e: Exception) {
                throw IllegalArgumentException("JSONPath 语法错误", e)
            }
        }
    }

/** Share one lazy JSON parse across all points bound to a packet. */
internal class Packet(
    private val payload: String,
) {
    private val json by lazy(LazyThreadSafetyMode.NONE) { Json.parseToJsonElement(payload) }

    fun value(point: Point): String {
        val field = point.path
        val raw =
            when {
                field.isEmpty() -> {
                    payload
                }

                else -> {
                    val selected =
                        try {
                            if (field.startsWith('$')) {
                                compiledPath(field).query(json).singleOrNull()?.value
                            } else {
                                (json as? JsonObject)?.get(field)
                            }
                        } catch (e: Exception) {
                            throw IllegalArgumentException("JSON 内容或路径无效", e)
                        }
                    require(selected is JsonPrimitive && selected !== JsonNull) { "路径需匹配一个非空标量" }
                    selected.content
                }
            }
        require(raw.isNotEmpty() && !raw.equals("null", ignoreCase = true)) { "无有效读数" }
        if (point.scale == 1.0 && point.offset == 0.0 && point.precision == -1) return raw
        val number = raw.toDoubleOrNull()
        require(number != null && number.isFinite()) { "数值转换失败" }
        val converted = number * point.scale + point.offset
        require(converted.isFinite() && point.precision in -1..10) { "数值超出范围" }
        val decimal = BigDecimal.valueOf(converted)
        return if (point.precision < 0) {
            decimal.stripTrailingZeros().toPlainString()
        } else {
            decimal.setScale(point.precision, RoundingMode.HALF_UP).toPlainString()
        }
    }
}

fun readValue(
    point: Point,
    payload: String,
): String = Packet(payload).value(point)

internal fun Point.wireValue(value: String): String {
    if (scale == 1.0 && offset == 0.0) return value
    val number = value.toDoubleOrNull() ?: return value
    require(number.isFinite() && scale.isFinite() && scale != 0.0 && offset.isFinite())
    return BigDecimal
        .valueOf(number)
        .subtract(BigDecimal.valueOf(offset))
        .divide(BigDecimal.valueOf(scale), MathContext.DECIMAL64)
        .stripTrailingZeros()
        .toPlainString()
}

internal fun Point.payload(wire: String): String {
    if (commandField.isEmpty()) return wire
    val value =
        when (commandType) {
            JsonValueType.STRING -> JsonPrimitive(wire)
            JsonValueType.NUMBER -> JsonPrimitive(requireNotNull(wire.toBigDecimalOrNull()) { "需要数值指令" })
            JsonValueType.BOOLEAN -> JsonPrimitive(wire.toBooleanStrict())
        }
    return buildJsonObject { put(commandField, value) }.toString()
}

internal fun sameValue(
    expected: String,
    observed: String,
): Boolean {
    if (expected == observed) return true
    val number = expected.toDoubleOrNull() ?: return false
    return number.isFinite() && number == observed.toDoubleOrNull()
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm:ss")

fun readingStatus(
    reading: Reading?,
    point: Point,
    now: Long,
): String {
    if (reading == null) return "未知 · 等待上报"
    if (reading.time <= 0) return "缓存 · 时间未知"
    val seconds = ((now - reading.time) / 1000).coerceAtLeast(0)
    val status =
        when {
            reading.cached -> "缓存"
            seconds >= point.staleSeconds -> "已过期"
            else -> "已更新"
        }
    val time = clockFormat.format(Instant.ofEpochMilli(reading.time).atZone(ZoneId.systemDefault()))
    return "$status · $time"
}

fun commandLabel(command: Command?): String =
    when (command) {
        null -> ""
        Command.SENDING -> "发送中"
        Command.SENT -> "已发送"
        Command.CONFIRMED -> "设备已确认"
        Command.TIMEOUT -> "确认超时"
        Command.FAILED -> "发送失败"
    }
