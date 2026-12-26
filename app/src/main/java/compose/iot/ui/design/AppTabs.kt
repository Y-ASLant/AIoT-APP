// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Appearance.kt) — GPL-3.0
package compose.iot.ui.design

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import compose.iot.ui.theme.LocalAppearance
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import kotlin.math.roundToInt

@Composable
internal fun AppTabs(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    minWidth: Dp = TabRowDefaults.TabRowWithContourMinWidth * LocalDensity.current.fontScale.coerceAtLeast(1f),
    height: Dp = 22.dp + 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f),
) {
    val spacing = 3.dp
    if (LocalAppearance.current.miuix) {
        TabRowWithContour(
            tabs = tabs,
            selectedTabIndex = selectedTabIndex,
            onTabSelected = onTabSelected,
            modifier = Modifier.fillMaxWidth(),
            minWidth = minWidth,
            maxWidth = 600.dp,
            height = height,
            itemSpacing = spacing,
        )
        return
    }

    val c = MaterialTheme.colorScheme
    val colors =
        SegmentedButtonDefaults.colors(
            activeContainerColor = c.primary,
            activeContentColor = c.onPrimary,
            activeBorderColor = Color.Transparent,
            inactiveContainerColor = c.surfaceContainerHighest,
            inactiveContentColor = c.onSurface,
            inactiveBorderColor = Color.Transparent,
        )
    val scroll = rememberScrollState()
    // Restore the selected segment even when large text makes the row wider than the viewport.
    LaunchedEffect(selectedTabIndex, tabs.size, scroll.viewportSize, scroll.maxValue) {
        if (scroll.viewportSize > 0 && scroll.maxValue > 0) {
            val width = scroll.viewportSize + scroll.maxValue
            val center = width * (selectedTabIndex + 0.5f) / tabs.size
            scroll.animateScrollTo((center - scroll.viewportSize / 2f).roundToInt().coerceIn(0, scroll.maxValue))
        }
    }
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().horizontalScroll(scroll).widthIn(min = minWidth * tabs.size + spacing * tabs.lastIndex),
        space = -spacing,
    ) {
        tabs.forEachIndexed { index, name ->
            val chosen = index == selectedTabIndex
            val start = if (index == 0 || chosen) 24.dp else 7.dp
            val end = if (index == tabs.lastIndex || chosen) 24.dp else 7.dp
            SegmentedButton(
                selected = chosen,
                onClick = { onTabSelected(index) },
                shape = RoundedCornerShape(start, end, end, start),
                modifier = Modifier.heightIn(min = maxOf(height, 48.dp)),
                colors = colors,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                icon = {},
            ) {
                Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
