package compose.iot.core.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import compose.iot.NotificationLink
import compose.iot.R
import compose.iot.core.Hub
import compose.iot.core.Point
import compose.iot.core.Reading
import compose.iot.core.Rule
import compose.iot.core.RuleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal const val ALERT_CHANNEL = "point_alerts"
private const val NOTICE_ID = 1

internal fun Context.alertsAllowed(): Boolean {
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        return false
    }
    val manager = getSystemService(NotificationManager::class.java) ?: return false
    val channel = manager.getNotificationChannel(ALERT_CHANNEL) ?: return false
    return manager.areNotificationsEnabled() && channel.importance != NotificationManager.IMPORTANCE_NONE
}

class Alerts(
    private val context: Context,
    private val hub: Hub,
    private val scope: CoroutineScope,
) {
    private val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
    private val prefs = context.getSharedPreferences("alert_state", Context.MODE_PRIVATE)
    private val states = mutableMapOf<String, AlertState>()
    private var checkPermissionAfter = 0L

    fun start() {
        manager.createNotificationChannel(NotificationChannel(ALERT_CHANNEL, "数据点告警", NotificationManager.IMPORTANCE_HIGH))
        scope.launch(Dispatchers.IO) {
            for ((id, encoded) in prefs.all) {
                try {
                    states[id] = Json.decodeFromString<AlertState>(encoded as String)
                } catch (_: SerializationException) {
                    prefs.edit().remove(id).apply()
                }
            }
            hub.config.collectLatest { workspace ->
                val monitored =
                    buildMap {
                        for (rule in workspace.rules) {
                            if (!rule.enabled) continue
                            val point = workspace.points.find { it.id == rule.pointId && it.enabled } ?: continue
                            val device = workspace.devices.find { it.id == point.deviceId && it.enabled } ?: continue
                            if (workspace.sources.none { it.id == device.sourceId && it.enabled }) continue
                            put(rule.id, Monitor(rule, point, device.name))
                        }
                    }
                states.entries.removeAll { (id, state) ->
                    val target = monitored[id]
                    if (target != null && state.matches(target.rule)) return@removeAll false
                    manager.cancel(id, NOTICE_ID)
                    prefs.edit().remove(id).apply()
                    true
                }
                if (monitored.isEmpty()) return@collectLatest
                combine(hub.readings, hub.now) { readings, now ->
                    for (target in monitored.values) {
                        evaluate(target, readings[target.point.id], now)
                    }
                }.collect()
            }
        }
    }

    private data class Monitor(
        val rule: Rule,
        val point: Point,
        val device: String,
    )

    private fun evaluate(
        target: Monitor,
        reading: Reading?,
        now: Long,
    ) {
        val (rule, point) = target
        val stored = states[rule.id]
        val old = stored ?: AlertState(rule, now)
        val next = old.advance(rule, point, reading, now)
        // An undelivered incident remains eligible when permission is granted later.
        if (old === next || (next.active && !canNotify())) {
            if (stored == null) {
                if (rule.type == RuleType.OFFLINE) save(rule.id, old) else states[rule.id] = old
            }
            return
        }
        if (!next.active && (!rule.recovery || !canNotify())) {
            manager.cancel(rule.id, NOTICE_ID)
            save(rule.id, next)
            return
        }
        val title = (if (next.active) "告警" else "已恢复") + " · ${point.name}"
        val details =
            when {
                !next.active && rule.type == RuleType.OFFLINE -> "已重新收到上报"
                rule.type == RuleType.OFFLINE -> rule.conditionText(point)
                else -> "${rule.conditionText(point)} · 当前 ${reading?.value}${point.unit}"
            }
        val notice =
            NotificationCompat
                .Builder(context, ALERT_CHANNEL)
                .setSmallIcon(if (next.active) R.drawable.ic_alert else R.drawable.ic_recovered)
                .setColor(context.getColor(if (next.active) R.color.alert else R.color.monitor))
                .setSubText(target.device)
                .setContentTitle(title)
                .setContentText(details)
                .setStyle(NotificationCompat.BigTextStyle().bigText(details))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setSilent(!next.active)
                .setContentIntent(NotificationLink.ALERTS.open(context, point.id))
                .addAction(0, "历史记录", NotificationLink.HISTORY.open(context, point.id))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .build()
        // Persist the edge before publishing, on the IO dispatcher, even on an immediate process exit.
        save(rule.id, next)
        try {
            manager.notify(rule.id, NOTICE_ID, notice)
        } catch (_: SecurityException) {
            // Notification permission can be revoked between the check and delivery.
            save(rule.id, old)
        }
    }

    private fun canNotify(): Boolean {
        val elapsed = SystemClock.elapsedRealtime()
        if (elapsed < checkPermissionAfter) return false
        if (context.alertsAllowed()) return true
        checkPermissionAfter = elapsed + 5000
        return false
    }

    private fun save(
        id: String,
        state: AlertState,
    ) {
        states[id] = state
        prefs.edit().putString(id, Json.encodeToString(state)).commit()
    }
}
