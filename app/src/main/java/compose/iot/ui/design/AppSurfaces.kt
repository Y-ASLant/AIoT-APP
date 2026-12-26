// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Appearance.kt, Hyper.kt, MiCorners.kt) — GPL-3.0
package compose.iot.ui.design

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.takeOrElse
import compose.iot.ui.theme.LocalAppearance
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextButtonColors
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonColors as MaterialButtonColors
import androidx.compose.material3.ButtonDefaults as MaterialButtons
import androidx.compose.material3.TextButton as MaterialTextButton
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiContentColor

internal val themeCardRadius: Dp
    @Composable get() = if (LocalAppearance.current.miuix) 22.dp else 26.dp

@Composable
internal fun AppCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = themeCardRadius,
    insideMargin: PaddingValues = CardDefaults.InsideMargin,
    colors: CardColors? = null,
    showIndication: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalAppearance.current.miuix) {
        val cardColors = colors ?: CardDefaults.defaultColors()
        if (onClick == null) {
            Card(modifier, cornerRadius, insideMargin, cardColors, content)
        } else {
            Card(
                modifier = modifier,
                cornerRadius = cornerRadius,
                insideMargin = insideMargin,
                colors = cardColors,
                showIndication = showIndication,
                onClick = onClick,
                content = content,
            )
        }
        return
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = colors?.color ?: MaterialTheme.colorScheme.surfaceContainer,
        contentColor = colors?.contentColor ?: MaterialTheme.colorScheme.onSurface,
    ) {
        val action =
            if (onClick == null) {
                Modifier
            } else {
                Modifier.clickable(
                    interactionSource = null,
                    indication = if (showIndication) LocalIndication.current else null,
                    role = Role.Button,
                    onClick = onClick,
                )
            }
        CompositionLocalProvider(MiContentColor provides LocalContentColor.current) {
            Column(modifier = action.padding(insideMargin), content = content)
        }
    }
}

private val actionRadius = 20.dp
private val actionPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

@Composable
private fun actionShapes(
    cornerRadius: Dp,
    minHeight: Dp,
) = if (cornerRadius.isSpecified) {
    MaterialButtons.shapes(shape = RoundedCornerShape(cornerRadius))
} else {
    MaterialButtons.shapesFor(minHeight)
}

@Composable
internal fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = Dp.Unspecified,
    minHeight: Dp = 40.dp,
    colors: TextButtonColors = ButtonDefaults.textButtonColors(),
    insideMargin: PaddingValues = actionPadding,
    textStyle: TextStyle? = null,
) {
    if (LocalAppearance.current.miuix) {
        TextButton(
            cornerRadius = cornerRadius.takeOrElse { actionRadius },
            text = text,
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            minWidth = 68.dp,
            minHeight = minHeight,
            insideMargin = insideMargin,
            colors = colors,
            textStyle = textStyle,
        )
    } else {
        MaterialTextButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = minHeight),
            shapes = actionShapes(cornerRadius, minHeight),
            contentPadding = insideMargin,
            colors =
                remember(colors) {
                    MaterialButtonColors(colors.color, colors.textColor, colors.disabledColor, colors.disabledTextColor)
                },
        ) {
            Text(text, style = textStyle ?: LocalTextStyle.current, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = Dp.Unspecified,
    minHeight: Dp = ButtonDefaults.MinHeight,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalAppearance.current.miuix) {
        Button(
            cornerRadius = cornerRadius.takeOrElse { actionRadius },
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            minHeight = minHeight,
            colors = colors,
            insideMargin = insideMargin,
        ) {
            CompositionLocalProvider(LocalContentColor provides MiContentColor.current) { content() }
        }
    } else {
        MaterialButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = minHeight),
            shapes = actionShapes(cornerRadius, minHeight),
            contentPadding = insideMargin,
            colors =
                remember(colors) {
                    MaterialButtonColors(colors.color, colors.contentColor, colors.disabledColor, colors.disabledContentColor)
                },
        ) {
            CompositionLocalProvider(MiContentColor provides LocalContentColor.current) { content() }
        }
    }
}
