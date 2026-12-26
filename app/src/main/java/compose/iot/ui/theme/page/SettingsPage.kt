package compose.iot.ui.theme.page

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import compose.iot.AiotApp
import compose.iot.AppState
import compose.iot.mqtt.MqttForegroundService

private val cornerLabels = listOf("小圆角", "默认", "大圆角")

@Composable
fun SettingsPage() {
    val context = LocalContext.current
    val prefs = (context.applicationContext as AiotApp).preferencesManager
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun setKeepAlive(enabled: Boolean) {
        AppState.appKeepAlive.value = enabled
        prefs.appKeepAlive = enabled
        if (!enabled) {
            MqttForegroundService.stop(context)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        MqttForegroundService.start(context)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("圆角风格", style = MaterialTheme.typography.titleMedium)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    cornerLabels.forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = AppState.cornerShapeLevel.intValue == index,
                            onClick = {
                                AppState.cornerShapeLevel.intValue = index
                                prefs.cornerShapeLevel = index
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, cornerLabels.size),
                        ) {
                            Text(label)
                        }
                    }
                }
            }
        }

        val keepAlive = AppState.appKeepAlive.value
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = keepAlive, role = Role.Switch, onValueChange = ::setKeepAlive)
                        .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("通知栏保活", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "显示常驻通知，帮助保持后台连接。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = keepAlive, onCheckedChange = null)
            }
        }
    }
}
