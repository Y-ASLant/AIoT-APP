package compose.iot.ui.v2

import androidx.annotation.Keep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.*
import kotlinx.serialization.Serializable

// Keep connection strings, credentials and sample payloads out of the navigation back stack.
@Serializable
internal data class DeviceEditor(
    val page: Page,
    val id: String? = null,
) {
    @Keep
    enum class Page { MQTT, HA, SOURCE, NEW_DEVICE, DEVICE, NEW_POINT, POINT, DISCOVER, SAMPLE, ADD_TILE }

    companion object {
        fun connect(protocol: Protocol) = DeviceEditor(if (protocol == Protocol.MQTT) Page.MQTT else Page.HA)
    }
}

@Composable
internal fun DeviceEditorPage(
    hub: Hub,
    editor: DeviceEditor,
    close: () -> Unit,
) {
    // Keep the original draft and its parent stable while the save/delete transition runs.
    val workspace = remember(hub, editor) { hub.config.value }
    val id = editor.id
    when (editor.page) {
        DeviceEditor.Page.MQTT, DeviceEditor.Page.HA, DeviceEditor.Page.SOURCE -> {
            val source =
                remember(editor) {
                    when (editor.page) {
                        DeviceEditor.Page.MQTT -> Source(name = "", protocol = Protocol.MQTT, url = "ssl://", enabled = true)
                        DeviceEditor.Page.HA -> Source(name = "", protocol = Protocol.HA, url = "https://", enabled = true)
                        else -> workspace.sources.find { it.id == id }
                    }
                }
            if (source != null) return ServerForm(hub, workspace, source, close)
        }

        DeviceEditor.Page.NEW_DEVICE, DeviceEditor.Page.DEVICE -> {
            val device =
                remember(editor) {
                    if (editor.page == DeviceEditor.Page.NEW_DEVICE) {
                        workspace.sources.find { it.id == id }?.let { Device(sourceId = it.id, name = "") }
                    } else {
                        workspace.devices.find { it.id == id }
                    }
                }
            if (device != null) return DeviceForm(hub, workspace, device, close)
        }

        DeviceEditor.Page.NEW_POINT, DeviceEditor.Page.POINT -> {
            val existing = if (editor.page == DeviceEditor.Page.POINT) workspace.points.find { it.id == id } else null
            val parentId = if (editor.page == DeviceEditor.Page.NEW_POINT) id else existing?.deviceId
            val device = workspace.devices.find { it.id == parentId }
            val protocol = workspace.sources.find { it.id == device?.sourceId }?.protocol
            if (device != null && protocol != null) {
                val point =
                    remember(editor) {
                        existing ?: Point(deviceId = device.id, name = "", topic = "", path = if (protocol == Protocol.HA) "state" else "")
                    }
                return PointForm(hub, workspace, point, protocol, close)
            }
        }

        DeviceEditor.Page.DISCOVER -> {
            val live by hub.config.collectAsStateWithLifecycle()
            val source = live.sources.find { it.id == id }
            if (source != null) return EntityBrowser(hub, live, source, close)
        }

        DeviceEditor.Page.SAMPLE -> {
            val device = workspace.devices.find { it.id == id }
            if (device != null) return SampleForm(hub, workspace, device, close)
        }

        DeviceEditor.Page.ADD_TILE -> {
            val point = workspace.points.find { it.id == id }
            if (point != null) return PointTileForm(hub, workspace, point, close)
        }
    }
    LaunchedEffect(editor) {
        hub.notify("编辑对象已不存在")
        close()
    }
}
