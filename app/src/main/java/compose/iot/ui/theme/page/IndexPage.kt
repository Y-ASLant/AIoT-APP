package compose.iot.ui.theme.page

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import compose.iot.R
import compose.iot.mqtt.CardStyle
import compose.iot.mqtt.DeviceType
import compose.iot.mqtt.ServerType
import compose.iot.mqtt.SubscriptionCard
import compose.iot.mqtt.cardId
import compose.iot.mqtt.isSwitchOn
import compose.iot.ui.components.InputCardContent
import compose.iot.ui.components.PushButtonCardContent
import compose.iot.ui.components.SensorCardContent
import compose.iot.ui.components.SliderCardContent
import compose.iot.ui.components.SwitchCardContent
import compose.iot.ui.theme.function.MqttSubscribeDialog
import compose.iot.ui.theme.function.SensorHistoryBottomSheet
import compose.iot.ui.theme.function.label
import compose.iot.ui.viewmodel.IndexViewModel
import compose.iot.ui.viewmodel.UiEvent
import kotlinx.coroutines.launch

@Composable
fun IndexPage(viewModel: IndexViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val filteredCards = remember(uiState.subscriptionCards, uiState.selectedDeviceType) {
        uiState.subscriptionCards.filter { it.deviceType == uiState.selectedDeviceType }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowSnackbar ->
                    snackbarHostState.showSnackbar(event.message, duration = SnackbarDuration.Short)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (viewModel.mqttManager.isConnected()) {
                        viewModel.showAddDialog()
                    } else {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                message = "请先连接EMQX服务器，然后才可以新增加设备",
                                duration = SnackbarDuration.Short,
                            )
                        }
                    }
                },
            ) {
                Icon(Icons.Default.Add, contentDescription = "添加设备")
            }
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                DeviceType.entries.forEachIndexed { index, type ->
                    SegmentedButton(
                        selected = uiState.selectedDeviceType == type,
                        onClick = { viewModel.selectDeviceType(type) },
                        shape = SegmentedButtonDefaults.itemShape(index, DeviceType.entries.size),
                    ) {
                        Text(type.label)
                    }
                }
            }

            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(144.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = 16.dp, bottom = 88.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalItemSpacing = 16.dp,
            ) {
                if (filteredCards.isEmpty()) {
                    item(span = StaggeredGridItemSpan.FullLine) { EmptyState() }
                } else {
                    items(
                        items = filteredCards,
                        key = { card -> card.cardId },
                        span = { card ->
                            if (card.deviceType == DeviceType.ACTUATOR) {
                                StaggeredGridItemSpan.FullLine
                            } else {
                                StaggeredGridItemSpan.SingleLane
                            }
                        },
                    ) { card ->
                        DeviceCardItem(
                            card = card,
                            value = uiState.cardValues[card.cardId],
                            isLoading = card.cardId in uiState.loadingCards,
                            continuousSliderMode = uiState.continuousSliderMode,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }
    }

    val selectedSensor = uiState.selectedSensorCard
    if (uiState.showHistoryBottomSheet && selectedSensor != null) {
        SensorHistoryBottomSheet(
            sensorName = selectedSensor.displayName,
            unitSuffix = selectedSensor.unitSuffix,
            historyData = uiState.sensorHistoryData,
            onDismiss = viewModel::dismissHistory,
            onClearHistory = viewModel::clearHistory,
        )
    }

    if (uiState.showSubscribeDialog) {
        val editingCard = uiState.editingCard
        MqttSubscribeDialog(
            onDismissRequest = viewModel::dismissDialog,
            editingCard = editingCard,
            onDelete = viewModel::deleteCard,
            onSubscribe = { card -> viewModel.saveCard(card, editingCard) },
        )
    }
}

@Composable
private fun EmptyState() {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 64.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.data),
                contentDescription = null,
                modifier = Modifier.size(96.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "暂无设备\n点击右下角按钮添加设备",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DeviceCardItem(
    card: SubscriptionCard,
    value: String?,
    isLoading: Boolean,
    continuousSliderMode: Boolean,
    viewModel: IndexViewModel,
) {
    val cardContent: @Composable ColumnScope.() -> Unit = {
        val isSensor = card.deviceType == DeviceType.SENSOR
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClickLabel = if (isSensor) "查看历史数据" else null,
                    onClick = { if (isSensor) viewModel.showHistory(card) },
                    onLongClickLabel = "编辑设备",
                    onLongClick = { viewModel.editCard(card) },
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(card.displayName, style = MaterialTheme.typography.titleMedium)
            val server = when (card.serverType) {
                ServerType.EMQX -> "EMQX"
                ServerType.HomeAssistant -> "HA"
            }
            Text(
                text = "${card.deviceType.label} · $server",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CardBody(card, value, isLoading, continuousSliderMode, viewModel)
        }
    }

    when (card.cardStyle) {
        CardStyle.HIGHLIGHT -> ElevatedCard(content = cardContent)
        CardStyle.MINIMAL -> OutlinedCard(content = cardContent)
        CardStyle.FILLED -> Card(content = cardContent)
    }
}

@Composable
private fun CardBody(
    card: SubscriptionCard,
    value: String?,
    isLoading: Boolean,
    continuousSliderMode: Boolean,
    viewModel: IndexViewModel,
) {
    when {
        card.deviceType == DeviceType.SENSOR ->
            SensorCardContent(value = value, unitSuffix = card.unitSuffix)
        card.isButtonStyle ->
            SwitchCardContent(
                isOn = card.isSwitchOn(value),
                isLoading = isLoading,
                onToggle = { viewModel.toggleSwitch(card, it) },
            )
        card.isSliderStyle ->
            SliderCardContent(
                externalValue = value?.toFloatOrNull() ?: card.sliderMin,
                min = card.sliderMin,
                max = card.sliderMax,
                step = card.sliderStep,
                unitSuffix = card.unitSuffix,
                continuousMode = continuousSliderMode,
                onSend = { viewModel.changeSlider(card, it) },
                onToggleContinuousMode = viewModel::toggleContinuousMode,
            )
        card.isPushButtonStyle ->
            PushButtonCardContent { onComplete, onError ->
                viewModel.pressButton(card, onComplete, onError)
            }
        else ->
            InputCardContent { text, onComplete, onError ->
                viewModel.sendInput(card, text, onComplete, onError)
            }
    }
}
