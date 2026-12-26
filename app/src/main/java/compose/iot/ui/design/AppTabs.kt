package compose.iot.ui.design

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour

@Composable
internal fun AppTabs(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    minWidth: Dp = TabRowDefaults.TabRowWithContourMinWidth * LocalDensity.current.fontScale.coerceAtLeast(1f),
    height: Dp = 24.dp + 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f),
) {
    TabRowWithContour(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        modifier = Modifier.fillMaxWidth(),
        minWidth = minWidth,
        maxWidth = 600.dp,
        height = height,
        cornerRadius = 8.dp,
        itemSpacing = 3.dp,
    )
}
