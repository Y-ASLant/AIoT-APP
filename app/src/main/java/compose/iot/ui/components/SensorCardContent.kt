package compose.iot.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
    val styles = MiuixTheme.textStyles
    val summary = MiuixTheme.colorScheme.onSurfaceVariantSummary
    if (value == null || value == "unknown") {
        Text(
            if (value == null) "等待数据" else "状态未知",
            style = styles.body1,
            color = summary,
        )
        return
    }

    val unitSize = styles.body2.fontSize
    val reading =
        remember(value, unitSuffix, summary, unitSize) {
            buildAnnotatedString {
                append(value)
                if (unitSuffix.isNotBlank()) {
                    withStyle(SpanStyle(color = summary, fontSize = unitSize, fontWeight = FontWeight.Normal)) {
                        append(" ")
                        append(unitSuffix)
                    }
                }
            }
        }
    Text(
        text = reading,
        modifier = Modifier.fillMaxWidth(),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        style =
            when {
                value.length <= 5 -> styles.title1
                value.length <= 9 -> styles.title2
                else -> styles.headline1
            },
        fontWeight = FontWeight.SemiBold,
    )
}
