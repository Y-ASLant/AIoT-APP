package compose.iot.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import compose.iot.ui.design.AppSwitchPreference

/**
 * 开关控制卡片内容
 *
 * @param isOn 当前开关状态
 * @param isLoading 是否正在发送指令（禁用交互）
 * @param onToggle 用户切换开关时的回调
 */
@Composable
fun SwitchCardContent(
    isOn: Boolean,
    isLoading: Boolean,
    label: String = if (isOn) "已开启" else "已关闭",
    onToggle: (Boolean) -> Unit,
) {
    AppSwitchPreference(
        title = label,
        checked = isOn,
        enabled = !isLoading,
        onCheckedChange = onToggle,
        insideMargin = PaddingValues(vertical = 4.dp),
    )
}
