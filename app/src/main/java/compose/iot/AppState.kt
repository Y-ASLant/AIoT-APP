package compose.iot

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/**
 * 全局界面设置
 */
object AppState {
    val cornerShapeLevel = mutableIntStateOf(1)
    val appKeepAlive = mutableStateOf(false)
}
