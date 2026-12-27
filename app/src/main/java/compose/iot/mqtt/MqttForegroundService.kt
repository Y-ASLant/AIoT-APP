package compose.iot.mqtt

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import compose.iot.AiotApp
import compose.iot.NotificationLink
import compose.iot.R
import compose.iot.core.Link
import compose.iot.core.Workspace
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

private const val MONITOR_ID = 1001
private const val MONITOR_CHANNEL = "MQTT_KEEP_ALIVE"

class MqttForegroundService : Service() {
    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        val manager = requireNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(
            NotificationChannel(MONITOR_CHANNEL, "后台监控", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                setSound(null, null)
            },
        )
        val builder =
            NotificationCompat
                .Builder(this, MONITOR_CHANNEL)
                .setSmallIcon(R.drawable.ic_monitor)
                .setColor(getColor(R.color.monitor))
                .setSubText("后台监控")
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(NotificationLink.DASHBOARD.open(this))
                .addAction(0, "设备", NotificationLink.DEVICES.open(this))
                .addAction(0, "告警规则", NotificationLink.ALERTS.open(this))

        fun render(status: MonitorStatus) = builder.setContentTitle(status.title).setContentText(status.detail).build()

        val hub = (application as AiotApp).hub
        var shown = monitorStatus(hub.config.value, hub.links.value, hub.ready.value, hub.failure.value)
        startForeground(MONITOR_ID, render(shown))
        scope.launch {
            combine(hub.config, hub.links, hub.ready, hub.failure, ::monitorStatus)
                .conflate()
                .collect { status ->
                    if (status == shown) return@collect
                    if (manager.areNotificationsEnabled()) {
                        manager.notify(MONITOR_ID, render(status))
                        shown = status
                        // Coalesce reconnect bursts without losing the last state.
                        delay(1000)
                    }
                }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) = stopSelf()

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, MqttForegroundService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MqttForegroundService::class.java))
        }
    }
}

internal data class MonitorStatus(
    val title: String,
    val detail: String,
)

internal fun monitorStatus(
    workspace: Workspace,
    links: Map<String, Link>,
    ready: Boolean,
    failure: String?,
): MonitorStatus {
    if (failure != null) return MonitorStatus("本地数据异常", "打开应用查看详情")
    if (!ready) return MonitorStatus("正在启动", "读取本地配置")
    val sources = workspace.sources
    if (sources.isEmpty()) return MonitorStatus("未接入数据源", "可在设备页添加 MQTT 或 Home Assistant")

    var online = 0
    var connecting = 0
    var retrying = 0
    var disabled = 0
    for (source in sources) {
        when (if (source.enabled) links[source.id] else Link.DISABLED) {
            Link.CONNECTED -> online++
            Link.RETRYING -> retrying++
            Link.CONNECTING, null -> connecting++
            Link.DISABLED -> disabled++
        }
    }
    val title =
        if (disabled == sources.size) {
            "数据源已全部停用"
        } else {
            buildString {
                append("$online / ${sources.size} 数据源在线")
                if (retrying > 0) append(" · $retrying 个重连中")
                if (connecting > 0) append(" · $connecting 个连接中")
            }
        }
    val detail = "${workspace.devices.size} 台设备 · ${workspace.points.size} 个数据点 · ${workspace.rules.size} 条告警规则"
    return MonitorStatus(title, detail)
}
