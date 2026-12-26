package compose.iot.core.alerts

import compose.iot.core.Point
import compose.iot.core.Reading
import compose.iot.core.Rule
import compose.iot.core.RuleType
import kotlinx.serialization.Serializable

/** The open incident and the cooldown are independent. Time passing never re-arms an open incident. */
@Serializable
internal data class AlertState(
    val pointId: String,
    val type: RuleType,
    val threshold: Double,
    val since: Long,
    val active: Boolean = false,
    val lastAlert: Long? = null,
) {
    constructor(rule: Rule, now: Long) : this(rule.pointId, rule.type, rule.threshold, now)

    fun matches(rule: Rule) = pointId == rule.pointId && type == rule.type && threshold == rule.threshold

    fun advance(
        rule: Rule,
        point: Point,
        reading: Reading?,
        now: Long,
    ): AlertState {
        val abnormal = rule.abnormal(point, reading, now, since) ?: return this
        if (abnormal == active) return this
        if (!abnormal) return copy(active = false)
        if (lastAlert != null && now - lastAlert in 0L until rule.cooldownSeconds * 1000L) return this
        return copy(active = true, lastAlert = now)
    }
}

/** Unknown is not recovery. A cached timestamp proves silence but not current reachability. */
internal fun Rule.abnormal(
    point: Point,
    reading: Reading?,
    now: Long,
    since: Long? = null,
): Boolean? {
    if (type == RuleType.OFFLINE) {
        val reported = reading?.time?.takeIf { it > 0 }
        val reference = reported ?: since ?: return null
        if (now - reference >= threshold * 1000.0) return true
        return if (reported != null && !reading.cached) false else null
    }
    if (reading == null || reading.cached || reading.time <= 0 || now - reading.time >= point.staleSeconds * 1000L) return null
    val value = reading.value.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
    return when (type) {
        RuleType.HIGH -> value > threshold
        RuleType.LOW -> value < threshold
        else -> value <= threshold
    }
}

internal fun Rule.conditionText(point: Point): String =
    when (type) {
        RuleType.HIGH, RuleType.LOW -> "${type.label} ${threshold.toString().removeSuffix(".0")}${point.unit}"
        RuleType.BATTERY -> "低电量 ≤ ${threshold.toString().removeSuffix(".0")}%"
        RuleType.OFFLINE -> "离线 · ${threshold.toString().removeSuffix(".0")} 秒无上报"
    }
