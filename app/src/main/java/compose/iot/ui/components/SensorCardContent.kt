package compose.iot.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 传感器数据展示卡片内容
 *
 * @param value 当前传感器值（null 表示尚未接收到数据）
 * @param unitSuffix 数值单位后缀
 */
@Composable
fun SensorCardContent(
    value: String?,
    unitSuffix: String,
) {
    val waiting = value == null || value == "unknown"
    Text(
        text =
            when (value) {
                null -> "等待数据…"
                "unknown" -> "状态未知"
                else -> "$value$unitSuffix"
            },
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        style = if (waiting) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.title2,
        color = if (waiting) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface,
    )
}
