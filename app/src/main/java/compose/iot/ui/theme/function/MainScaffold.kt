package compose.iot.ui.theme.function

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import compose.iot.R
import compose.iot.ui.theme.page.AboutPage
import compose.iot.ui.theme.page.DashPage
import compose.iot.ui.theme.page.IndexPage
import compose.iot.ui.theme.page.SettingsPage

private enum class Tab(val label: String, val title: String) {
    DEVICES("首页", "设备中心"),
    CONNECTIONS("面板", "连接设置"),
    SETTINGS("设置", "系统设置"),
    ABOUT("关于", "关于"),
}

@Composable
fun MainScaffold(navController: NavController) {
    var selected by rememberSaveable { mutableStateOf(Tab.DEVICES) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    val active = tab == selected
                    NavigationBarItem(
                        selected = active,
                        onClick = { selected = tab },
                        icon = { TabIcon(tab, active) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        Crossfade(
            targetState = selected,
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "page_switch",
        ) { tab ->
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(title = { Text(tab.title) }, windowInsets = WindowInsets(0))
                when (tab) {
                    Tab.DEVICES -> IndexPage()
                    Tab.CONNECTIONS -> DashPage(navController)
                    Tab.SETTINGS -> SettingsPage()
                    Tab.ABOUT -> AboutPage(navController)
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: Tab, active: Boolean) {
    val drawable =
        when (tab) {
            Tab.DEVICES -> if (active) R.drawable.bnbfill else R.drawable.bnbline
            Tab.CONNECTIONS -> if (active) R.drawable.boardfill else R.drawable.boardline
            Tab.ABOUT -> if (active) R.drawable.terminalboxfill else R.drawable.terminalboxline
            Tab.SETTINGS -> {
                Icon(if (active) Icons.Filled.Settings else Icons.Outlined.Settings, contentDescription = null)
                return
            }
        }
    Icon(painterResource(drawable), contentDescription = null, modifier = Modifier.size(24.dp))
}
