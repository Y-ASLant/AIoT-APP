package compose.iot.ui.theme.page

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import compose.iot.mqtt.MqttManager
import compose.iot.ui.components.ConnectionStatusCard
import compose.iot.ui.components.ConnectionSwitchCard
import compose.iot.ui.components.ConnectionTopBar
import compose.iot.ui.components.CredentialField
import kotlinx.coroutines.launch

@Composable
fun LoginPage(
    navController: NavController,
    mqttManager: MqttManager,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var isConnected by remember { mutableStateOf(mqttManager.isConnected()) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val sharedPreferences =
        remember { context.getSharedPreferences("mqtt_settings", Context.MODE_PRIVATE) }
    var serverIp by remember {
        mutableStateOf(sharedPreferences.getString("server_ip", "mqtt.aslant.top") ?: "")
    }
    var serverPort by remember {
        mutableStateOf(sharedPreferences.getString("server_port", "1883") ?: "")
    }
    var clientId by remember {
        mutableStateOf(sharedPreferences.getString("client_id", "ComposeApplication") ?: "")
    }
    var autoConnect by remember {
        mutableStateOf(sharedPreferences.getBoolean("auto_connect", false))
    }
    var username by remember {
        mutableStateOf(sharedPreferences.getString("username", "ASLant") ?: "ASLant")
    }
    val password = remember { TextFieldState(sharedPreferences.getString("password", "").orEmpty()) }

    fun connectToMqtt() {
        // 保存配置
        val passwordText = password.text.toString()
        sharedPreferences.edit {
            putString("server_ip", serverIp)
            putString("server_port", serverPort)
            putString("client_id", clientId)
            putString("username", username)
            putString("password", passwordText)
        }
        val serverUri = "tcp://$serverIp:$serverPort"
        mqttManager.setServerUri(serverUri)
        mqttManager.setClientId(clientId)
        mqttManager.setUsername(username)
        mqttManager.setPassword(passwordText)
        mqttManager.connect(
            onConnectComplete = {
                isConnected = true
                scope.launch { snackbarHostState.showSnackbar("服务器连接成功") }
            },
            onError = { error ->
                isConnected = false
                scope.launch { snackbarHostState.showSnackbar(error) }
            },
        )
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = { ConnectionTopBar("MQTT 连接设置", navController) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { paddingValues ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .consumeWindowInsets(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ConnectionStatusCard(
                connected = isConnected,
                icon = if (isConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                title = if (isConnected) "已连接到服务器" else "服务器未连接",
                description = if (isConnected) "$serverIp:$serverPort" else "请检查网络或配置信息",
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "网络连接",
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedTextField(
                    value = serverIp,
                    onValueChange = { serverIp = it },
                    label = { Text("服务器地址") },
                    leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = serverPort,
                    onValueChange = { serverPort = it },
                    label = { Text("端口") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("Client ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "身份验证",
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("用户名") },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                CredentialField(state = password, label = "密码")
            }

            ConnectionSwitchCard(
                title = "后台自动连接",
                description = "应用启动时自动接入云端",
                checked = autoConnect,
            ) { checked ->
                autoConnect = checked
                sharedPreferences.edit { putBoolean("auto_connect", checked) }
            }

            Button(
                onClick = {
                    focusManager.clearFocus()
                    if (!isConnected) {
                        connectToMqtt()
                    } else {
                        mqttManager.disconnect()
                        isConnected = false
                        scope.launch { snackbarHostState.showSnackbar("MQTT 服务器已断开") }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isConnected) "断开连接" else "连接服务器")
            }
        }
    }
}
