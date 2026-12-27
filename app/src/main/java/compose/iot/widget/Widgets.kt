package compose.iot.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import compose.iot.AiotApp
import compose.iot.MainActivity
import compose.iot.R
import compose.iot.core.Command
import compose.iot.core.Hub
import compose.iot.core.Link
import compose.iot.core.Point
import compose.iot.core.Reading
import compose.iot.core.Workspace
import compose.iot.core.commandLabel
import compose.iot.core.readingStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val revision = MutableStateFlow(0L)
private val bindingEdits = Mutex()
private val day = DateTimeFormatter.ofPattern("MM-dd")
internal const val CONTROL = "compose.iot.widget.CONTROL"
private const val CHOOSE = "compose.iot.widget.CHOOSE"

private fun Context.bindings() = getSharedPreferences("point_widgets", Context.MODE_PRIVATE)

private fun Context.widgetIds() =
    AppWidgetManager
        .getInstance(this)
        .getAppWidgetIds(ComponentName(this, PointWidgetProvider::class.java))

private fun Context.boundPoint(id: Int) = bindings().getString(id.toString(), null)

// A live widget without a selection is different from a removed widget.
internal class WidgetBinding(
    val pointId: String?,
)

internal suspend fun Context.widgetBinding(id: Int): WidgetBinding? =
    withContext(Dispatchers.IO) {
        if (id in widgetIds()) WidgetBinding(boundPoint(id)) else null
    }

internal suspend fun Context.bindPoint(
    id: Int,
    pointId: String,
    hub: Hub,
) = withContext(Dispatchers.IO) {
    bindingEdits.withLock {
        if (id in widgetIds() &&
            hub.config.value.points
                .any { it.id == pointId }
        ) {
            bindings().edit().putString(id.toString(), pointId).apply()
            revision.update { it + 1 }
        }
    }
}

// Keep rebind/delete serialized with the final validation and return to the caller's dispatcher to send.
internal suspend fun Context.sendIfBound(
    id: Int,
    pointId: String,
    send: () -> Unit,
): Boolean =
    bindingEdits.withLock {
        if (widgetBinding(id)?.pointId != pointId) return false
        send()
        true
    }

class PointWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val hub = (context.applicationContext as AiotApp).hub
        onWorker {
            // Keep a cold-start broadcast alive until the persisted workspace has loaded.
            withTimeoutOrNull(7500) { hub.ready.first { it } }
            for (id in appWidgetIds) {
                val card = hub.card(context.boundPoint(id))
                appWidgetManager.updateAppWidget(id, card.views(context, id, hub.now.value))
            }
            revision.update { it + 1 }
        }
    }

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        onWorker {
            bindingEdits.withLock {
                val edit = context.bindings().edit()
                for (id in appWidgetIds) edit.remove(id.toString())
                edit.apply()
                revision.update { it + 1 }
            }
        }
    }

    private fun onWorker(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }
}

class Widgets(
    private val context: Context,
    private val hub: Hub,
    private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch(Dispatchers.IO) {
            val manager = AppWidgetManager.getInstance(context)
            revision.collectLatest {
                val ids = context.widgetIds()
                if (ids.isEmpty()) return@collectLatest
                val bound = ids.associateWith { context.boundPoint(it) }
                val displayed = mutableMapOf<Int, WidgetCard>()
                combine(hub.config, hub.readings, hub.now, hub.commands, hub.links) { _, _, _, _, _ ->
                    for ((id, pointId) in bound) {
                        val card = hub.card(pointId)
                        if (displayed[id] == card) continue
                        manager.updateAppWidget(id, card.views(context, id, hub.now.value))
                        displayed[id] = card
                    }
                }.collect()
            }
        }
    }
}

internal fun Workspace.linkLabel(
    point: Point,
    links: Map<String, Link>,
): String {
    val source = sourceFor(point)
    if (!point.enabled || devices.none { it.id == point.deviceId && it.enabled } || source?.enabled != true) return "已停用"
    return when (links[source.id]) {
        Link.CONNECTED -> "服务已连接"
        Link.RETRYING -> "服务重连中"
        Link.CONNECTING -> "服务连接中"
        else -> "服务未连接"
    }
}

private fun Hub.card(pointId: String?): WidgetCard {
    val workspace = config.value
    val point = workspace.points.find { it.id == pointId }
    if (point == null) return WidgetCard(if (pointId == null) "AIoT 数据点" else "数据点已移除", null, null, null, "", false)
    val device = workspace.devices.find { it.id == point.deviceId }
    val reading = readings.value[point.id]
    val stale = reading != null && now.value - reading.time >= point.staleSeconds * 1000L
    return WidgetCard(
        device?.name.orEmpty(),
        point,
        reading,
        commands.value[point.id],
        workspace.linkLabel(point, links.value),
        stale,
    )
}

private data class WidgetCard(
    val title: String,
    val point: Point?,
    val reading: Reading?,
    val command: Command?,
    val link: String,
    val stale: Boolean,
) {
    fun views(
        context: Context,
        id: Int,
        now: Long,
    ): RemoteViews =
        RemoteViews(context.packageName, R.layout.point_widget).apply {
            val choose = widgetIntent(context, id, CHOOSE)
            setOnClickPendingIntent(R.id.point_widget_choose, choose)
            setViewVisibility(R.id.point_widget_control, if (point?.writable == true) View.VISIBLE else View.GONE)
            if (point == null) {
                // Launchers may reapply this layout on top of the previous point's RemoteViews.
                setTextViewText(R.id.point_widget_title, title)
                setTextViewText(R.id.point_widget_value, context.getString(R.string.point_widget_initial))
                setTextViewText(R.id.point_widget_time, "")
                setTextViewText(R.id.point_widget_status, "")
                setOnClickPendingIntent(R.id.point_widget_body, choose)
                return@apply
            }
            setTextViewText(R.id.point_widget_title, "${point.name.take(64)} · ${title.take(64)}")
            val open =
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            setOnClickPendingIntent(R.id.point_widget_body, open)
            val text = if (reading == null) "—" else reading.value.take(128) + point.unit.take(32)
            setTextViewText(R.id.point_widget_value, text)
            val date =
                if (reading != null && reading.time > 0) {
                    day.format(Instant.ofEpochMilli(reading.time).atZone(ZoneId.systemDefault())) + " · "
                } else {
                    ""
                }
            setTextViewText(R.id.point_widget_time, date + readingStatus(reading, point, now))
            val status = if (command == null) link else "${commandLabel(command)} · $link"
            setTextViewText(R.id.point_widget_status, status)
            if (point.writable) setOnClickPendingIntent(R.id.point_widget_control, widgetIntent(context, id, CONTROL))
        }
}

// Widget id + action are the PendingIntent identity. The launcher cannot supply a target or a command.
private fun widgetIntent(
    context: Context,
    id: Int,
    action: String,
): PendingIntent =
    PendingIntent.getActivity(
        context,
        id,
        Intent(context, WidgetActivity::class.java)
            .setAction(action)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )
