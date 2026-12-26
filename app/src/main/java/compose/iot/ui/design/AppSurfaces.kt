package compose.iot.ui.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val themeCardRadius = 14.dp
internal val actionRadius = 12.dp
private val actionPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
private val rowShape = RoundedCornerShape(actionRadius)

// Miuix draws its indication over the entire row. Clip before the click target, not its content.
internal fun Modifier.clipRowFeedback(): Modifier = clip(rowShape)

@Composable
internal fun SectionHeading(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        title,
        modifier = modifier.padding(start = 2.dp, top = 6.dp).semantics { heading() },
        style = MiuixTheme.textStyles.headline2,
        color = MiuixTheme.colorScheme.onSurface,
    )
}

@Composable
internal fun AppCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = themeCardRadius,
    insideMargin: PaddingValues = CardDefaults.InsideMargin,
    colors: CardColors = CardDefaults.defaultColors(),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick == null) {
        Card(modifier, cornerRadius, insideMargin, colors, content)
    } else {
        Card(
            modifier = modifier,
            cornerRadius = cornerRadius,
            insideMargin = insideMargin,
            colors = colors,
            showIndication = true,
            onClick = onClick,
            content = content,
        )
    }
}

@Composable
internal fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = actionRadius,
    minHeight: Dp = 48.dp,
    colors: TextButtonColors = ButtonDefaults.textButtonColors(),
    insideMargin: PaddingValues = actionPadding,
    textStyle: TextStyle? = null,
) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        cornerRadius = cornerRadius,
        minHeight = minHeight,
        insideMargin = insideMargin,
        colors = colors,
        textStyle = textStyle,
    )
}

@Composable
internal fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = actionRadius,
    minHeight: Dp = 48.dp,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    insideMargin: PaddingValues = actionPadding,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        cornerRadius = cornerRadius,
        minHeight = minHeight,
        colors = colors,
        insideMargin = insideMargin,
        content = content,
    )
}
