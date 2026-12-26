package compose.iot.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class Protocol { MQTT, HA }

enum class Link { DISABLED, CONNECTING, CONNECTED, RETRYING }

enum class Command { SENDING, SENT, CONFIRMED, TIMEOUT, FAILED }

enum class JsonValueType(
    val label: String,
) {
    STRING("字符串"),
    NUMBER("数值"),
    BOOLEAN("布尔值"),
}

enum class Style { FILLED, MINIMAL, HIGHLIGHT }

enum class Control(
    val label: String,
) {
    VALUE("数值"),
    GAUGE("仪表盘"),
    BATTERY("电量"),
    PROGRESS("进度"),
    INDICATOR("状态灯"),
    LOG("文本日志"),
    CHART("折线图"),
    VIDEO("视频"),
    SWITCH("开关"),
    SLIDER("滑块"),
    BUTTON("点动按钮"),
    INPUT("输入框"),
    RGB("调色器"),
    SELECT("下拉选择"),
    JOYSTICK("摇杆"),
    DIRECTION("方向控制"),
}

enum class RuleType(
    val label: String,
) {
    HIGH("高于"),
    LOW("低于"),
    BATTERY("低电量"),
    OFFLINE("离线"),
}

@Serializable
data class Source(
    val id: String = newId(),
    val name: String,
    val protocol: Protocol,
    val url: String,
    val enabled: Boolean = false,
    val clientId: String = "aiot-${newId().take(12)}",
    val pollSeconds: Int = 5,
    val qos: Int = 0,
    val retain: Boolean = false,
    val willTopic: String = "",
    val willPayload: String = "",
    val group: String = "",
)

// Secrets never enter the serializable configuration, even for local backups.
data class Credentials(
    val username: String = "",
    val password: String = "",
)

@Serializable
data class Device(
    val id: String = newId(),
    val sourceId: String,
    val name: String,
    val group: String = "",
    val enabled: Boolean = true,
)

@Serializable
data class Point(
    val id: String = newId(),
    val deviceId: String,
    val name: String,
    val topic: String,
    val path: String = "",
    val unit: String = "",
    val scale: Double = 1.0,
    val offset: Double = 0.0,
    val precision: Int = -1,
    val writable: Boolean = false,
    val commandTopic: String = "",
    val commandField: String = "",
    val commandType: JsonValueType = JsonValueType.STRING,
    val onValue: String = "1",
    val offValue: String = "0",
    val buttonValue: String = "1",
    val min: Float = 0f,
    val max: Float = 100f,
    val step: Float = 1f,
    val options: List<String> = emptyList(),
    val staleSeconds: Int = 300,
    val enabled: Boolean = true,
)

@Serializable
data class Tile(
    val id: String = newId(),
    val pointId: String,
    val control: Control = Control.VALUE,
    val style: Style = Style.FILLED,
    val width: Int = 1,
    val title: String = "",
)

@Serializable
data class Board(
    val id: String = newId(),
    val name: String,
    val tiles: List<Tile> = emptyList(),
)

@Serializable
data class Rule(
    val id: String = newId(),
    val pointId: String,
    val type: RuleType,
    val threshold: Double,
    val cooldownSeconds: Int = 300,
    val recovery: Boolean = true,
    val enabled: Boolean = true,
)

@Serializable
data class Workspace(
    val sources: List<Source> = emptyList(),
    val devices: List<Device> = emptyList(),
    val points: List<Point> = emptyList(),
    val boards: List<Board> = listOf(Board(name = "首页")),
    val rules: List<Rule> = emptyList(),
    val historyDays: Int = 30,
    val historyLimit: Int = 5000,
) {
    fun sourceFor(point: Point): Source? {
        val device = devices.find { it.id == point.deviceId } ?: return null
        return sources.find { it.id == device.sourceId }
    }
}

data class Reading(
    val value: String,
    val time: Long,
    val cached: Boolean = false,
)

data class LogEntry(
    val time: Long,
    val sourceId: String,
    val topic: String,
    val text: String,
    val kind: String,
)

data class Entity(
    val id: String,
    val name: String,
    val state: String,
    val unit: String,
)

interface Hub {
    val config: StateFlow<Workspace>
    val links: StateFlow<Map<String, Link>>
    val readings: StateFlow<Map<String, Reading>>
    val commands: StateFlow<Map<String, Command>>
    val logs: StateFlow<List<LogEntry>>
    val messages: SharedFlow<String>
    val now: StateFlow<Long>

    fun edit(change: (Workspace) -> Workspace)

    fun saveSource(
        source: Source,
        credentials: Credentials,
    )

    fun credentials(sourceId: String): Credentials

    suspend fun entities(sourceId: String): List<Entity>

    fun send(
        pointId: String,
        value: String,
        motion: Boolean = false,
    )

    fun publish(
        sourceId: String,
        topic: String,
        payload: String,
        qos: Int,
        retain: Boolean,
    )

    fun monitor(
        sourceId: String,
        filter: String?,
    )

    fun history(
        pointId: String,
        limit: Int = 100000,
    ): Flow<List<Reading>>

    fun clearHistory(pointId: String)

    fun notify(message: String)
}
