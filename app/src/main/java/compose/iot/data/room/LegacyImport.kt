package compose.iot.data.room

import androidx.room.Entity
import androidx.room.PrimaryKey
import compose.iot.core.Board
import compose.iot.core.Control
import compose.iot.core.Credentials
import compose.iot.core.Device
import compose.iot.core.JsonValueType
import compose.iot.core.Point
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.Style
import compose.iot.core.Tile
import compose.iot.core.Workspace
import compose.iot.core.validEntityId
import compose.iot.core.validatePoint
import compose.iot.core.validateSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement

// Keep the v1 column names and affinities. Enum names are raw strings so that a
// single obsolete value cannot prevent opening the database.
@Serializable
@Entity(tableName = "subscription_cards", primaryKeys = ["topic", "jsonParam"])
internal data class LegacyCard(
    val topic: String,
    val displayName: String = "",
    val jsonParam: String = "",
    val unitSuffix: String = "",
    val cardStyle: String = "MINIMAL",
    val deviceType: String = "SENSOR",
    val serverType: String = "",
    val isButtonStyle: Boolean = false,
    val switchOnValue: String = "1",
    val switchOffValue: String = "0",
    val isSliderStyle: Boolean = false,
    val sliderMin: Float = 0f,
    val sliderMax: Float = 100f,
    val sliderStep: Float = 1f,
    val isPushButtonStyle: Boolean = false,
    val buttonValue: String = "1",
)

@Entity(tableName = "sensor_history")
internal class LegacyHistory(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val cardId: String,
    val value: String,
    val timestamp: Long,
    val unitSuffix: String,
)

internal class LegacyImport(
    val workspace: Workspace,
    val points: List<PointCache>,
    val samples: List<Sample>,
    val credentials: Map<String, Credentials>,
    val notices: List<String>,
)

private data class Channel(
    val protocol: Protocol,
    val topic: String,
    val field: String,
)

private fun LegacyCard.channel(): Channel {
    // The HA list used pseudo-topics; the device editor also accepted bare IDs.
    // Explicit EMQX topics in the same namespace must stay MQTT.
    val ha = serverType == "HomeAssistant" || (serverType.isEmpty() && topic.startsWith("homeassistant/"))
    if (!ha) return Channel(Protocol.MQTT, topic, jsonParam)
    val entity = topic.trim().removePrefix("homeassistant/").removeSuffix("/state")
    return Channel(Protocol.HA, entity, jsonParam.ifBlank { "state" })
}

private fun LegacyCard.control(channel: Channel): Control =
    when {
        deviceType != "ACTUATOR" -> Control.VALUE
        isButtonStyle -> Control.SWITCH
        isSliderStyle -> Control.SLIDER
        isPushButtonStyle || (channel.protocol == Protocol.HA && channel.topic.startsWith("input_button.")) -> Control.BUTTON
        else -> Control.INPUT
    }

private fun LegacyCard.point(
    channel: Channel,
    deviceId: String,
    control: Control,
): Point {
    val ha = channel.protocol == Protocol.HA
    val range = sliderMax - sliderMin
    val validRange = range.isFinite() && range > 0f
    val step = if (sliderStep.isFinite() && sliderStep > 0f) sliderStep else 1f
    val writable = control != Control.VALUE
    return Point(
        deviceId = deviceId,
        name = displayName.ifBlank { channel.topic },
        topic = channel.topic,
        // All old parameters were literal JSON field names, even those starting with '$'.
        path = if (channel.field.startsWith('$')) "$[${Json.encodeToString(channel.field)}]" else channel.field,
        unit = unitSuffix,
        writable = writable,
        commandField = if (writable && !ha) channel.field else "",
        commandType = if (!ha && control == Control.SLIDER) JsonValueType.NUMBER else JsonValueType.STRING,
        onValue = if (ha) "on" else switchOnValue,
        offValue = if (ha) "off" else switchOffValue,
        buttonValue = if (ha) "press" else buttonValue,
        min = if (validRange) sliderMin else 0f,
        max = if (validRange) sliderMax else 100f,
        step = if (validRange) maxOf(step, range / 10_000f) else 1f,
    )
}

private fun mqttAddress(settings: Map<String, *>): String {
    val address = (settings["server_ip"] as? String ?: "mqtt.aslant.top").trim().trimEnd('/')
    val scheme = address.substringBefore("://", "tcp")
    val host = address.substringAfter("://")
    val port = settings["server_port"] ?: if (scheme == "ssl") "8883" else "1883"
    val authority =
        when {
            !host.startsWith('[') && host.count { it == ':' } > 1 -> "[$host]:$port"
            ':' in host.substringAfter(']') -> host
            else -> "$host:$port"
        }
    return "$scheme://$authority"
}

private fun haAddress(settings: Map<String, *>): String {
    val address = (settings["server_url"] as? String).orEmpty().trim().trimEnd('/')
    return if (address.isBlank() || "://" in address) address else "http://$address"
}

private val cardFormat =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

internal fun importLegacy(
    roomCards: List<LegacyCard>,
    history: List<LegacyHistory>,
    cardJson: String?,
    mqtt: Map<String, *>,
    ha: Map<String, *>,
    switches: Map<String, *>,
    sliders: Map<String, *>,
): LegacyImport {
    val notices = mutableListOf<String>()
    val cards = linkedMapOf<Channel, LegacyCard>()
    val aliases = mutableMapOf<String, Channel>()
    var conflicts = 0
    var invalid = 0

    fun accept(card: LegacyCard) {
        val channel = card.channel()
        if (channel.topic.isBlank()) {
            invalid++
            return
        }
        val old = cards.putIfAbsent(channel, card)
        if (old != null && old.copy(topic = card.topic, jsonParam = card.jsonParam, serverType = card.serverType) != card) conflicts++
        // Legacy history IDs were ambiguous when a topic or field contained ':'.
        // Map a raw ID only once, preferring the Room card that recorded it.
        val prior = aliases.putIfAbsent("${card.topic}:${card.jsonParam}", channel)
        if (prior != null && prior != channel) conflicts++
    }

    roomCards.forEach(::accept)
    if (!cardJson.isNullOrBlank()) {
        val array =
            try {
                cardFormat.parseToJsonElement(cardJson) as? JsonArray
            } catch (_: SerializationException) {
                null
            }
        if (array == null) invalid++
        array?.forEach { item ->
            try {
                accept(cardFormat.decodeFromJsonElement<LegacyCard>(item))
            } catch (_: SerializationException) {
                invalid++
            }
        }
    }

    val sources = linkedMapOf<Protocol, Source>()
    val credentials = mutableMapOf<String, Credentials>()

    fun addSource(
        source: Source,
        auth: Credentials,
    ) {
        // Do not copy malformed URLs (notably embedded credentials) into exports.
        sources[source.protocol] =
            if (validateSource(source) == null) {
                source
            } else {
                notices += "${source.name} 地址缺失或无效，已停用，请重新填写。"
                source.copy(url = "", enabled = false)
            }
        if (auth.username.isNotEmpty() || auth.password.isNotEmpty()) credentials[source.id] = auth
    }

    if (mqtt.isNotEmpty() || cards.keys.any { it.protocol == Protocol.MQTT }) {
        addSource(
            Source(
                name = "MQTT",
                protocol = Protocol.MQTT,
                url = mqttAddress(mqtt),
                clientId = (mqtt["client_id"] as? String).orEmpty().ifBlank { "ComposeApplication" },
                enabled = mqtt["auto_connect"] == true,
            ),
            Credentials((mqtt["username"] as String?).orEmpty(), (mqtt["password"] as String?).orEmpty()),
        )
    }
    if (ha.isNotEmpty() || cards.keys.any { it.protocol == Protocol.HA }) {
        val token = (ha["access_token"] as String?).orEmpty()
        addSource(
            Source(
                name = "Home Assistant",
                protocol = Protocol.HA,
                url = haAddress(ha),
                pollSeconds = (ha["polling_interval"] as? Int ?: 3).coerceIn(1, 86400),
                enabled = token.isNotBlank(),
            ),
            Credentials(password = token),
        )
    }

    val devices = linkedMapOf<Pair<Protocol, String>, Device>()
    val points = linkedMapOf<Channel, Point>()
    val tiles = mutableListOf<Tile>()
    val cache = mutableMapOf<String, PointCache>()
    for ((channel, card) in cards) {
        val device =
            devices.getOrPut(channel.protocol to channel.topic) {
                Device(sourceId = sources.getValue(channel.protocol).id, name = channel.topic)
            }
        val control = card.control(channel)
        var point = card.point(channel, device.id, control)
        if ((channel.protocol == Protocol.HA && !validEntityId(channel.topic)) || validatePoint(point) != null) {
            invalid++
            point = point.copy(enabled = false)
        }
        points[channel] = point
        cache[point.id] = PointCache(point.id)
        tiles += Tile(pointId = point.id, control = control, style = Style.entries.find { it.name == card.cardStyle } ?: Style.MINIMAL)
        if (channel.protocol == Protocol.HA) aliases.putIfAbsent("homeassistant/${channel.topic}/state:${channel.field}", channel)
    }

    val samples =
        history.mapNotNull { record ->
            val channel = aliases[record.cardId] ?: return@mapNotNull null
            val id = points.getValue(channel).id
            val old = cache.getValue(id)
            val count = old.sampleCount + 1
            cache[id] =
                if (old.value == null || record.timestamp >= old.time) {
                    PointCache(id, record.value, record.timestamp, count)
                } else {
                    old.copy(sampleCount = count)
                }
            Sample(id, record.value, record.timestamp)
        }

    // There was no timestamp in the actuator preferences. Never invent an
    // observation (or a default 'off') for a control with no saved state.
    val restored = mutableSetOf<String>()
    for ((alias, channel) in aliases) {
        val point = points.getValue(channel)
        if (point.id in restored) continue
        val value =
            when (cards.getValue(channel).control(channel)) {
                Control.SWITCH -> (switches[alias] as? Boolean)?.let { if (it) point.onValue else point.offValue }
                Control.SLIDER -> (sliders[alias] as? Number)?.toFloat()?.takeIf { it.isFinite() }?.toString()
                else -> null
            } ?: continue
        cache[point.id] = cache.getValue(point.id).copy(value = value, time = 0)
        restored += point.id
    }

    if (cards.isNotEmpty()) notices += "已迁移 ${cards.size} 张旧卡片和 ${samples.size} 条历史记录。"
    if (conflicts > 0) notices += "旧配置有 $conflicts 处冲突，已优先保留设备中心的记录，原数据仍在本机。"
    if (invalid > 0) notices += "有 $invalid 项旧配置无法识别，已跳过或停用，原数据仍在本机。"
    if (samples.size < history.size) notices += "未匹配卡片的历史仍保留在旧数据表中。"
    return LegacyImport(
        Workspace(
            sources = sources.values.toList(),
            devices = devices.values.toList(),
            points = points.values.toList(),
            boards = listOf(Board(name = "首页", tiles = tiles)),
            // Do not expire old readings on the very first 2.0 startup.
            historyDays = if (samples.isEmpty()) 30 else 3650,
        ),
        cache.values.toList(),
        samples,
        credentials,
        notices,
    )
}
