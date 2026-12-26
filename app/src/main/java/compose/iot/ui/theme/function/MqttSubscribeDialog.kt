package compose.iot.ui.theme.function

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import compose.iot.mqtt.*

@Composable
fun MqttSubscribeDialog(
    onDismissRequest: () -> Unit,
    onSubscribe: (SubscriptionCard) -> Unit,
    onDelete: (SubscriptionCard) -> Unit,
    editingCard: SubscriptionCard?,
) {
    var topic by remember { mutableStateOf(editingCard?.topic ?: "") }
    var displayName by remember { mutableStateOf(editingCard?.displayName ?: "") }
    var jsonParam by remember { mutableStateOf(editingCard?.jsonParam ?: "") }
    var unitSuffix by remember { mutableStateOf(editingCard?.unitSuffix ?: "") }
    var cardStyle by remember { mutableStateOf(editingCard?.cardStyle ?: CardStyle.FILLED) }
    var deviceType by remember { mutableStateOf(editingCard?.deviceType ?: DeviceType.SENSOR) }
    var serverType by remember { mutableStateOf(editingCard?.serverType ?: ServerType.EMQX) }
    var control by remember {
        mutableStateOf(
            when {
                editingCard?.isButtonStyle == true -> Control.SWITCH
                editingCard?.isSliderStyle == true -> Control.SLIDER
                editingCard?.isPushButtonStyle == true -> Control.BUTTON
                else -> Control.INPUT
            },
        )
    }
    var switchOnValue by remember { mutableStateOf(editingCard?.switchOnValue ?: "1") }
    var switchOffValue by remember { mutableStateOf(editingCard?.switchOffValue ?: "0") }
    var buttonValue by remember { mutableStateOf(editingCard?.buttonValue ?: "1") }
    var sliderMin by remember { mutableStateOf(editingCard?.sliderMin?.toString() ?: "0") }
    var sliderMax by remember { mutableStateOf(editingCard?.sliderMax?.toString() ?: "100") }
    var sliderStep by remember { mutableStateOf(editingCard?.sliderStep?.toString() ?: "1") }
    val isActuator = deviceType == DeviceType.ACTUATOR
    val isMqtt = serverType == ServerType.EMQX

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = if (editingCard != null) "编辑设备" else "添加设备") },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ChoiceGroup("服务类型", ServerType.entries, serverType, { serverType = it }) {
                    when (it) {
                        ServerType.EMQX -> "EMQX"
                        ServerType.HomeAssistant -> "Home Assistant"
                    }
                }
                ChoiceGroup("设备类型", DeviceType.entries, deviceType, { deviceType = it }) { it.label }

                CardField(
                    value = topic,
                    onChange = { topic = it },
                    label = if (isMqtt) "MQTT 主题" else "HA 实体 ID",
                    placeholder = if (isMqtt) "例如：device/status" else "例如：sensor.temperature",
                )
                CardField(displayName, { displayName = it }, "显示名称", "例如: 温度")
                CardField(jsonParam, { jsonParam = it }, "JSON 字段", "例如: state")
                CardField(unitSuffix, { unitSuffix = it }, "单位后缀（可选）", "例如: °C")

                if (isActuator) {
                    ChoiceGroup("控制类型", Control.entries, control, { control = it }) { it.label }

                    when (control) {
                        Control.SWITCH -> {
                            CardField(switchOnValue, { switchOnValue = it }, "开启时的值", "例如: 1")
                            CardField(switchOffValue, { switchOffValue = it }, "关闭时的值", "例如: 0")
                        }
                        Control.SLIDER -> {
                            CardField(sliderMin, { sliderMin = it }, "最小值", keyboardType = KeyboardType.Decimal)
                            CardField(sliderMax, { sliderMax = it }, "最大值", keyboardType = KeyboardType.Decimal)
                            CardField(sliderStep, { sliderStep = it }, "步进值", keyboardType = KeyboardType.Decimal)
                        }
                        Control.BUTTON ->
                            CardField(buttonValue, { buttonValue = it }, "按钮值", "按钮点击时发送的值", singleLine = false)
                        Control.INPUT -> Unit
                    }
                }

                ChoiceGroup("卡片样式", CardStyle.entries, cardStyle, { cardStyle = it }) {
                    when (it) {
                        CardStyle.HIGHLIGHT -> "高亮"
                        CardStyle.MINIMAL -> "简约"
                        CardStyle.FILLED -> "填充"
                    }
                }

                if (editingCard != null) {
                    FilledTonalButton(
                        onClick = { onDelete(editingCard) },
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text("删除此卡片")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSubscribe(
                        SubscriptionCard(
                            topic = topic,
                            displayName = displayName,
                            jsonParam = jsonParam,
                            unitSuffix = unitSuffix,
                            cardStyle = cardStyle,
                            deviceType = deviceType,
                            serverType = serverType,
                            isButtonStyle = isActuator && control == Control.SWITCH,
                            isSliderStyle = isActuator && control == Control.SLIDER,
                            isPushButtonStyle = isActuator && control == Control.BUTTON,
                            switchOnValue = if (isActuator) switchOnValue else "1",
                            switchOffValue = if (isActuator) switchOffValue else "0",
                            buttonValue = if (isActuator) buttonValue else "1",
                            sliderMin = if (isActuator) sliderMin.toFloatOrNull() ?: 0f else 0f,
                            sliderMax = if (isActuator) sliderMax.toFloatOrNull() ?: 100f else 100f,
                            sliderStep = if (isActuator) sliderStep.toFloatOrNull() ?: 1f else 1f,
                        ),
                    )
                },
                enabled = topic.isNotBlank() && displayName.isNotBlank() && jsonParam.isNotBlank(),
            ) {
                Text(if (editingCard != null) "更新" else "添加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("取消")
            }
        },
    )
}

internal val DeviceType.label: String
    get() =
        when (this) {
            DeviceType.SENSOR -> "传感器"
            DeviceType.ACTUATOR -> "执行器"
        }

@Composable
private fun CardField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { hint -> { Text(hint) } },
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        singleLine = singleLine,
    )
}

private enum class Control(val label: String) {
    SWITCH("开关"),
    SLIDER("滑块"),
    BUTTON("按钮"),
    INPUT("输入"),
}

@Composable
private fun <T> ChoiceGroup(
    title: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            options.forEach { option ->
                Row(
                    modifier = Modifier
                        .selectable(
                            selected = selected == option,
                            role = Role.RadioButton,
                            onClick = { onSelect(option) },
                        )
                        .minimumInteractiveComponentSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioButton(selected = selected == option, onClick = null)
                    Text(label(option), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
