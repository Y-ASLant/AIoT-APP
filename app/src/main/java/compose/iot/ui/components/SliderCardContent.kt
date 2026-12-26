@file:Suppress("DefaultLocale")

package compose.iot.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 滑块控制卡片内容
 *
 * 支持「实时控制」和「松手发送」两种模式，自动处理本地拖拽位置与外部值同步。
 *
 * @param externalValue 由 ViewModel 提供的当前值（从服务器/持久化获取）
 * @param min 滑块最小值
 * @param max 滑块最大值
 * @param step 滑块步进
 * @param unitSuffix 数值单位后缀
 * @param continuousMode 是否启用实时控制模式
 * @param onSend 实时模式下每次滑动发送，否则仅在松手时发送
 * @param onToggleContinuousMode 切换实时控制模式
 */
@Composable
fun SliderCardContent(
    externalValue: Float,
    min: Float,
    max: Float,
    step: Float,
    unitSuffix: String,
    continuousMode: Boolean,
    onSend: (Float) -> Unit,
    onToggleContinuousMode: (Boolean) -> Unit,
) {
    val slider =
        remember(min, max, step) {
            val steps = if (step > 0f) (((max - min) / step).toInt() - 1).coerceAtLeast(0) else 0
            SliderState(value = externalValue, steps = steps, trackRange = min..max)
        }
    var isDragging by remember(slider) { mutableStateOf(false) }

    // 拖动期间不让设备回传的旧值覆盖手指位置。
    LaunchedEffect(slider, externalValue) {
        if (!isDragging) slider.value = externalValue
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = String.format("%.1f", slider.value) + unitSuffix,
            style = MaterialTheme.typography.titleLarge,
        )

        Slider(
            state = slider,
            onValueChange = { newValue ->
                isDragging = true
                slider.value = newValue
                if (continuousMode) onSend(slider.value)
            },
            onValueChangeFinished = {
                isDragging = false
                if (!continuousMode) onSend(slider.value)
            },
        )

        // 最小/最大值标签
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = String.format("%.1f", min),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = String.format("%.1f", max),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SwitchCardContent(
            isOn = continuousMode,
            isLoading = false,
            label = "实时控制",
            onToggle = onToggleContinuousMode,
        )
    }
}
