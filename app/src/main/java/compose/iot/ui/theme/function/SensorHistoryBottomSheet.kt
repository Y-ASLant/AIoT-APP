package compose.iot.ui.theme.function

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import compose.iot.mqtt.SensorHistoryData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SensorHistoryBottomSheet(
    sensorName: String,
    unitSuffix: String,
    historyData: List<SensorHistoryData>,
    onDismiss: () -> Unit,
    onClearHistory: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "$sensorName 历史数据",
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            if (historyData.isEmpty()) {
                item {
                    Text(
                        text = "暂无历史数据",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item {
                    val (average, min, max) = remember(historyData) {
                        SensorHistoryData.getStatistics(historyData)
                    }
                    Card {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HistoryRow("平均值", "$average$unitSuffix")
                            HistoryRow("最小值", "$min$unitSuffix")
                            HistoryRow("最大值", "$max$unitSuffix")
                        }
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onClearHistory,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Text("清除历史记录")
                        }
                    }
                    HistoryRow("时间", "数值", MaterialTheme.typography.titleMedium)
                }
                items(historyData) { data ->
                    HistoryRow(data.getFormattedTime(), data.getFormattedValue())
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    label: String,
    value: String,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = style)
        Text(value, modifier = Modifier.weight(1f), style = style, textAlign = TextAlign.End)
    }
}
