package compose.iot.ui.theme.page

import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import compose.iot.AiotApp
import compose.iot.mqtt.CardStyle
import compose.iot.mqtt.DeviceType
import compose.iot.mqtt.ServerType
import compose.iot.mqtt.SubscriptionCard
import compose.iot.mqtt.cardId
import compose.iot.ui.components.ConnectionTopBar
import compose.iot.ui.components.CredentialField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.enums.enumEntries

private data class HADevice(
    val entityId: String,
    val friendlyName: String,
    val state: String,
    val deviceClass: String?,
)

@Composable
fun HomeAssistantPage(navController: NavController) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("homeassistant_config", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current

    var serverUrl by remember { mutableStateOf(prefs.getString("server_url", "") ?: "") }
    val tokenState = remember { TextFieldState(prefs.getString("access_token", "").orEmpty()) }
    val accessToken = tokenState.text.toString()
    var pollingInterval by remember { mutableStateOf(prefs.getInt("polling_interval", 5).toString()) }
    var isLoading by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf<List<HADevice>>(emptyList()) }
    var showDeviceList by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    fun showMessage(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short) }
    }

    fun connect() {
        focusManager.clearFocus()
        if (serverUrl.isBlank() || accessToken.isBlank() || pollingInterval.isBlank()) {
            showMessage("请填写所有必填项")
            return
        }
        val interval = pollingInterval.toIntOrNull()
        if (interval == null || interval < 1) {
            showMessage("轮询间隔必须是大于0的整数")
            return
        }

        isLoading = true
        scope.launch {
            try {
                if (!testHAConnection(serverUrl, accessToken)) {
                    showMessage("连接失败，请检查配置")
                    return@launch
                }
                prefs.edit {
                    putString("server_url", serverUrl)
                    putString("access_token", accessToken)
                    putInt("polling_interval", interval)
                }
                devices = fetchHADevices(serverUrl, accessToken)
                showDeviceList = true
                showMessage("连接成功")
            } finally {
                isLoading = false
            }
        }
    }

    val filteredDevices =
        remember(devices, searchQuery) {
            if (searchQuery.isBlank()) {
                devices
            } else {
                devices.filter {
                    it.friendlyName.contains(searchQuery, ignoreCase = true) ||
                        it.entityId.contains(searchQuery, ignoreCase = true)
                }
            }
        }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            ConnectionTopBar(
                title = if (showDeviceList) "Home Assistant 设备" else "Home Assistant 配置",
                navController = navController,
            ) {
                if (showDeviceList) {
                    IconButton(
                        enabled = !isLoading,
                        onClick = {
                            focusManager.clearFocus()
                            isLoading = true
                            scope.launch {
                                devices = fetchHADevices(serverUrl, accessToken)
                                isLoading = false
                            }
                        },
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新设备列表")
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { paddingValues ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .consumeWindowInsets(paddingValues)
                    .pointerInput(focusManager) {
                        detectTapGestures { focusManager.clearFocus() }
                    },
        ) {
            if (!showDeviceList) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "网关详情",
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        OutlinedTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            label = { Text("服务器地址") },
                            placeholder = { Text("http://homeassistant.local:8123") },
                            leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isLoading,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        )
                        CredentialField(
                            state = tokenState,
                            label = "长期访问令牌 (Token)",
                            enabled = !isLoading,
                            imeAction = ImeAction.Next,
                        )
                        OutlinedTextField(
                            value = pollingInterval,
                            onValueChange = {
                                if (it.isEmpty() || it.toIntOrNull() != null) {
                                    pollingInterval = it
                                }
                            },
                            label = { Text("轮询间隔（秒）") },
                            placeholder = { Text("默认 5 秒") },
                            supportingText = { Text("决定设备状态的更新频率，建议设置为 3–30 秒。") },
                            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isLoading,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        )
                    }

                    Button(
                        onClick = ::connect,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isLoading,
                    ) {
                        Text(if (isLoading) "正在连接…" else "连接并获取设备")
                    }
                    if (isLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        label = { Text("搜索设备") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = {
                                    searchQuery = ""
                                    focusManager.clearFocus()
                                }) {
                                    Icon(Icons.Default.Clear, contentDescription = "清除搜索")
                                }
                            }
                        },
                    )
                    if (isLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Text(
                                text =
                                    when {
                                        devices.isEmpty() -> "暂无设备"
                                        searchQuery.isBlank() -> "共 ${devices.size} 个设备"
                                        else -> "共 ${devices.size} 个设备，匹配 ${filteredDevices.size} 个"
                                    },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        items(
                            items = filteredDevices,
                            key = { device -> device.entityId },
                        ) { device ->
                            Card(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .semantics { onClick(label = "添加到监控列表", action = null) },
                                onClick = {
                                    focusManager.clearFocus()

                                    val added = device.addToMonitor(context)
                                    showMessage(if (added) "已添加设备：${device.friendlyName}" else "该设备已添加")
                                },
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(device.friendlyName, style = MaterialTheme.typography.titleMedium)
                                    Text("ID: ${device.entityId}", style = MaterialTheme.typography.bodyMedium)
                                    Text("状态: ${device.state}", style = MaterialTheme.typography.bodyMedium)
                                    if (!device.deviceClass.isNullOrBlank() && device.deviceClass != "null") {
                                        Text("类型: ${device.deviceClass}", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun HADevice.toCard(): SubscriptionCard {
    val domain = entityId.substringBefore('.', missingDelimiterValue = "")
    val isActuator =
        when (domain) {
            "number", "switch", "button", "input_button", "light" -> true
            else -> deviceClass == "light" || deviceClass == "fan" || deviceClass == "cover" || deviceClass == "button"
        }
    val unit =
        when (deviceClass) {
            "temperature" -> "°C"
            "humidity" -> "%"
            else -> ""
        }

    return SubscriptionCard(
        topic = "homeassistant/$entityId/state",
        displayName = friendlyName,
        jsonParam = "state",
        cardStyle = CardStyle.MINIMAL,
        serverType = ServerType.HomeAssistant,
        deviceType = if (isActuator) DeviceType.ACTUATOR else DeviceType.SENSOR,
        unitSuffix = unit,
        isButtonStyle = domain == "switch" || domain == "light",
        isSliderStyle = domain == "number",
        isPushButtonStyle = domain == "button",
    )
}

private fun HADevice.addToMonitor(context: Context): Boolean {
    val card = toCard()
    val prefs = context.getSharedPreferences("subscription_cards", Context.MODE_PRIVATE)
    val existing = readCards(prefs.getString("cards", "[]") ?: "[]")
    if (existing.any { it.topic == card.topic }) return false

    val cards = JSONArray()
    existing.forEach { cards.put(it.toJson()) }
    cards.put(card.toJson())
    prefs.edit { putString("cards", cards.toString()) }

    if (card.deviceType == DeviceType.ACTUATOR) {
        val settings = (context.applicationContext as AiotApp).preferencesManager
        val isOn = state == "on"
        if (card.isSliderStyle) {
            settings.saveSliderState(card.cardId, if (isOn) 1f else 0f)
        } else {
            settings.saveSwitchState(card.cardId, isOn)
        }
    }
    return true
}

private fun readCards(json: String): List<SubscriptionCard> =
    try {
        val cards = JSONArray(json)
        List(cards.length()) { index -> cards.getJSONObject(index).toCard() }
    } catch (_: JSONException) {
        emptyList()
    }

private inline fun <reified T : Enum<T>> JSONObject.enumOrDefault(key: String, default: T): T {
    val name = optString(key)
    return enumEntries<T>().firstOrNull { it.name == name } ?: default
}

private fun JSONObject.toCard(): SubscriptionCard =
    SubscriptionCard(
        topic = getString("topic"),
        displayName = getString("displayName"),
        jsonParam = getString("jsonParam"),
        unitSuffix = getString("unitSuffix"),
        cardStyle = enumOrDefault("cardStyle", CardStyle.MINIMAL),
        deviceType = enumOrDefault("deviceType", DeviceType.SENSOR),
        serverType = enumOrDefault("serverType", ServerType.EMQX),
        isButtonStyle = optBoolean("isButtonStyle", false),
        isSliderStyle = optBoolean("isSliderStyle", false),
        isPushButtonStyle = optBoolean("isPushButtonStyle", false),
        switchOnValue = optString("switchOnValue", "1"),
        switchOffValue = optString("switchOffValue", "0"),
        buttonValue = optString("buttonValue", "1"),
        sliderMin = optDouble("sliderMin", 0.0).toFloat(),
        sliderMax = optDouble("sliderMax", 100.0).toFloat(),
        sliderStep = optDouble("sliderStep", 1.0).toFloat(),
    )

private fun SubscriptionCard.toJson(): JSONObject =
    JSONObject().apply {
        put("topic", topic)
        put("displayName", displayName)
        put("jsonParam", jsonParam)
        put("unitSuffix", unitSuffix)
        put("cardStyle", cardStyle.name)
        put("deviceType", deviceType.name)
        put("serverType", serverType.name)
        put("isButtonStyle", isButtonStyle)
        put("isSliderStyle", isSliderStyle)
        put("isPushButtonStyle", isPushButtonStyle)
        put("switchOnValue", switchOnValue)
        put("switchOffValue", switchOffValue)
        put("buttonValue", buttonValue)
        put("sliderMin", sliderMin)
        put("sliderMax", sliderMax)
        put("sliderStep", sliderStep)
    }

private suspend fun testHAConnection(serverUrl: String, accessToken: String): Boolean =
    requestHA(serverUrl, accessToken, endpoint = "", operation = "连接") { true } ?: false

private suspend fun fetchHADevices(serverUrl: String, accessToken: String): List<HADevice> =
    requestHA(serverUrl, accessToken, endpoint = "states", operation = "获取设备") { connection ->
        val array = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val entityId = item.getString("entity_id")
            val attributes = item.getJSONObject("attributes")
            HADevice(
                entityId = entityId,
                friendlyName = attributes.optString("friendly_name", entityId),
                state = item.getString("state"),
                deviceClass = attributes.optString("device_class", "null"),
            )
        }
    }.orEmpty()

private suspend fun <T : Any> requestHA(
    serverUrl: String,
    accessToken: String,
    endpoint: String,
    operation: String,
    readResponse: (HttpURLConnection) -> T,
): T? =
    withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val address = serverUrl.trim()
            val baseUrl = if (address.startsWith("http://") || address.startsWith("https://")) address else "http://$address"
            connection = URL("${baseUrl.removeSuffix("/")}/api/$endpoint").openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = true

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                readResponse(connection)
            } else {
                val error = connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "Unknown error"
                println("HA${operation}失败: HTTP $code - $error")
                null
            }
        } catch (e: Exception) {
            println("HA${operation}异常: ${e.message}")
            e.printStackTrace()
            null
        } finally {
            connection?.disconnect()
        }
    }
