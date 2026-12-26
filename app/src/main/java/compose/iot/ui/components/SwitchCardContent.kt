package compose.iot.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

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
    label: String = if (isOn) "开启" else "关闭",
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = isOn,
                enabled = !isLoading,
                role = Role.Switch,
                onValueChange = onToggle,
            )
            .minimumInteractiveComponentSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Switch(
            checked = isOn,
            enabled = !isLoading,
            onCheckedChange = null,
        )
    }
}
