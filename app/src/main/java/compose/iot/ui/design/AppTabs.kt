package compose.iot.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AppTabs(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    minWidth: Dp = TabRowDefaults.TabRowWithContourMinWidth * LocalDensity.current.fontScale.coerceAtLeast(1f),
    height: Dp = 24.dp + 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f),
) {
    val colors = MiuixTheme.colorScheme
    TabRowWithContour(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        colors =
            TabRowDefaults.tabRowColors(
                backgroundColor = colors.secondary,
                selectedContentColor = colors.primary,
            ),
        minWidth = minWidth,
        maxWidth = 600.dp,
        height = height,
        cornerRadius = actionRadius,
        itemSpacing = 3.dp,
        // A fading press overlay would cover the moving selection indicator.
        indication = null,
    )
}
