package compose.iot.ui.theme.page

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import compose.iot.R

private enum class Connection(val title: String, val description: String, val icon: Int, val route: String) {
    MQTT("MQTT", "服务器、账号与自动连接", R.drawable.fluentiot24regular, "login"),
    HA("Home Assistant", "访问令牌、轮询与实体管理", R.drawable.homeassistant, "homeassistant"),
    VIDEO("视频流", "测试连接与查看实时画面", R.drawable.videocam, "video_stream"),
}

@Composable
fun DashPage(navController: NavController) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Connection.entries.forEachIndexed { index, connection ->
            SegmentedListItem(
                onClick = { navController.navigate(connection.route) },
                shapes = ListItemDefaults.segmentedShapes(index, Connection.entries.size),
                leadingContent = {
                    Icon(
                        painter = painterResource(connection.icon),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                supportingContent = { Text(connection.description) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            ) {
                Text(connection.title)
            }
        }
    }
}
