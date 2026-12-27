package compose.iot.ui.design

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Search
import top.yukonga.miuix.kmp.icon.basic.SearchCleanup
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Filter the surrounding list in place, including while the keyboard is closed. */
@Composable
internal fun AppSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    label: String,
    placeholder: String = label,
) {
    val focus = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var expanded by remember { mutableStateOf(false) }
    // Miuix clears the query when collapsed while focused. Let focus leave first.
    LaunchedEffect(focused) {
        if (!focused) expanded = false
    }
    InputField(
        query = query,
        onQueryChange = onQueryChange,
        onSearch = { focus.clearFocus() },
        expanded = expanded,
        onExpandedChange = { expanded = it },
        interactionSource = interaction,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        label = placeholder,
        leadingIcon = {
            Icon(
                MiuixIcons.Basic.Search,
                null,
                Modifier.size(48.dp).padding(14.dp),
                tint = MiuixTheme.colorScheme.onSurfaceContainerHigh,
            )
        },
        trailingIcon = {
            if (query.isEmpty()) {
                Spacer(Modifier.width(SearchBarDefaults.TrailingIconEndPadding))
            } else {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                    Icon(MiuixIcons.Basic.SearchCleanup, "清空搜索", tint = MiuixTheme.colorScheme.onSurfaceContainerHighest)
                }
            }
        },
    )
}
