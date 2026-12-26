package compose.iot.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.SecureTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppSwitchPreference
import compose.iot.ui.design.AppTopBar
import compose.iot.ui.theme.LocalAppearance
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConnectionTopBar(
    title: String,
    navController: NavController,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    AppTopBar(
        title = title,
        onBack = {
            focusManager.clearFocus()
            navController.navigateUp()
        },
        actions = actions,
    )
}

@Composable
internal fun CredentialField(
    state: TextFieldState,
    label: String,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
) {
    val options = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction, autoCorrectEnabled = false)
    if (!LocalAppearance.current.miuix) {
        SecureTextField(
            state = state,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            label = { androidx.compose.material3.Text(label) },
            leadingIcon = { androidx.compose.material3.Icon(MiuixIcons.Lock, null) },
            textObfuscationMode = TextObfuscationMode.Hidden,
            keyboardOptions = options,
        )
        return
    }
    val colors = MiuixTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // Keep the platform's secure editing semantics: masking an ordinary text field still allows copying.
    BasicSecureTextField(
        state = state,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        enabled = enabled,
        textStyle = MiuixTheme.textStyles.main.copy(color = colors.onSurface),
        textObfuscationMode = TextObfuscationMode.Hidden,
        keyboardOptions = options,
        cursorBrush = SolidColor(colors.primary),
        interactionSource = interaction,
        decorator = { inner ->
            Row(
                modifier =
                    Modifier
                        .squircleSurface(if (focused) colors.primary else colors.secondaryContainer, TextFieldDefaults.CornerRadius)
                        .padding(2.dp)
                        .squircleSurface(colors.secondaryContainer, TextFieldDefaults.CornerRadius - 2.dp)
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(MiuixIcons.Lock, null, Modifier.size(21.dp), tint = colors.onSecondaryContainer)
                Column(Modifier.weight(1f)) {
                    if (state.text.isNotEmpty()) Text(label, style = MiuixTheme.textStyles.footnote2, color = colors.onSecondaryContainer)
                    Box {
                        if (state.text.isEmpty()) Text(label, color = colors.onSecondaryContainer)
                        inner()
                    }
                }
            }
        },
    )
}

@Composable
internal fun ConnectionSwitchCard(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        AppSwitchPreference(
            checked = checked,
            onCheckedChange = onCheckedChange,
            title = title,
            summary = description,
            enabled = enabled,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

@Composable
internal fun ConnectionStatusCard(
    connected: Boolean,
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    AppCard(modifier = modifier.fillMaxWidth()) {
        BasicComponent(
            title = title,
            summary = description.ifEmpty { null },
            startAction = {
                Icon(icon, null, Modifier.padding(end = 12.dp), tint = if (connected) colors.primary else colors.error)
            },
        )
    }
}
