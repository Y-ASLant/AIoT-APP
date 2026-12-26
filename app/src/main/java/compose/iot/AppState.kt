package compose.iot

import androidx.compose.runtime.mutableStateOf

/**
 * 全局界面设置
 */
object AppState {
    val appKeepAlive = mutableStateOf(false)
    val keepScreenOn = mutableStateOf(false)
}
