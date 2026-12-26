package compose.iot.ui.v2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import compose.iot.core.Control
import compose.iot.ui.design.themeCardRadius
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private val up = Offset(0f, 1f)
private val down = Offset(0f, -1f)
private val left = Offset(-1f, 0f)
private val right = Offset(1f, 0f)

// Coordinates are normalized to the pad, with positive Y pointing up.
internal fun padVector(
    x: Float,
    y: Float,
    directional: Boolean,
): Offset {
    if (abs(x) > 1f || abs(y) > 1f) return Offset.Zero
    if (directional) {
        val horizontal = abs(x) > 1f / 3f
        val vertical = abs(y) > 1f / 3f
        return when {
            horizontal == vertical -> Offset.Zero
            horizontal -> if (x > 0) right else left
            else -> if (y > 0) up else down
        }
    }
    val vector = Offset(x, y)
    val distance = vector.getDistance()
    return if (distance < 0.1f) Offset.Zero else vector / maxOf(1f, distance)
}

internal fun motionValue(
    vector: Offset,
    directional: Boolean,
): String =
    if (directional) {
        when (vector) {
            up -> "up"
            down -> "down"
            left -> "left"
            right -> "right"
            else -> "stop"
        }
    } else {
        "${(vector.x * 100).roundToInt()},${(vector.y * 100).roundToInt()}"
    }

/** Send the first movement immediately. Sample subsequent changes and refresh a held command. */
private class MotionSession(
    private val directional: Boolean,
    private val scope: CoroutineScope,
    private val send: (String) -> Unit,
) {
    var vector by mutableStateOf(Offset.Zero)
        private set
    private var stream: Job? = null
    private var pulse: Job? = null

    fun move(next: Offset) {
        if (next == Offset.Zero) return stop()
        if (next == vector) return
        vector = next
        if (stream != null && !directional) return
        stream?.cancel()
        var last = motionValue(next, directional)
        send(last)
        stream =
            scope.launch {
                var ticks = 0
                while (true) {
                    delay(80)
                    val current = motionValue(vector, directional)
                    ticks++
                    if (last != current || ticks >= 5) {
                        send(current)
                        last = current
                        ticks = 0
                    }
                }
            }
    }

    fun stop() {
        pulse?.cancel()
        pulse = null
        stream?.cancel()
        stream = null
        if (vector != Offset.Zero) {
            vector = Offset.Zero
            send(motionValue(Offset.Zero, directional))
        }
    }

    fun pulse(direction: Offset): Boolean {
        stop()
        move(direction)
        pulse =
            scope.launch {
                delay(250)
                stop()
            }
        return true
    }
}

@Composable
internal fun MotionPad(
    control: Control,
    enabled: Boolean,
    onSend: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val directional = control == Control.DIRECTION
    val currentSend by rememberUpdatedState(onSend)
    val session = remember(control, scope) { MotionSession(directional, scope) { currentSend(it) } }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(session) {
        resumed = true
        onPauseOrDispose {
            resumed = false
            session.stop()
        }
    }
    val active = enabled && resumed && LocalWindowInfo.current.isWindowFocused
    DisposableEffect(active, session) {
        onDispose { session.stop() }
    }
    val gesture =
        if (active) {
            Modifier.pointerInput(session) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    first.consume()
                    session.stop()
                    try {
                        var position = first.position
                        while (resumed) {
                            val x = 2f * position.x / size.width - 1f
                            val y = 1f - 2f * position.y / size.height
                            if (abs(x) > 1f || abs(y) > 1f) break
                            session.move(padVector(x, y, directional))
                            val event = awaitPointerEvent()
                            val change = event.changes.singleOrNull() ?: break
                            if (change.id != first.id || change.isConsumed || !change.pressed) break
                            change.consume()
                            position = change.position
                        }
                    } finally {
                        // Also runs for gesture cancellation, grid disposal and window focus loss.
                        session.stop()
                    }
                }
            }
        } else {
            Modifier
        }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .widthIn(max = 192.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .alpha(if (active) 1f else 0.5f)
                .then(gesture)
                .clearAndSetSemantics {
                    contentDescription = "${control.label}，按住移动、松开停止"
                    if (active) {
                        customActions =
                            listOf(
                                CustomAccessibilityAction("向上点动") { session.pulse(up) },
                                CustomAccessibilityAction("向下点动") { session.pulse(down) },
                                CustomAccessibilityAction("向左点动") { session.pulse(left) },
                                CustomAccessibilityAction("向右点动") { session.pulse(right) },
                                CustomAccessibilityAction("停止") {
                                    session.stop()
                                    true
                                },
                            )
                    } else {
                        disabled()
                    }
                },
        ) {
            if (directional) {
                DirectionKey(Alignment.TopCenter, session.vector == up, -90f)
                DirectionKey(Alignment.BottomCenter, session.vector == down, 90f)
                DirectionKey(AbsoluteAlignment.CenterLeft, session.vector == left, 180f)
                DirectionKey(AbsoluteAlignment.CenterRight, session.vector == right, 0f)
                DirectionKey(Alignment.Center, session.vector == Offset.Zero)
            } else {
                val track = MiuixTheme.colorScheme.secondaryContainer
                val rim = MiuixTheme.colorScheme.outline
                val knob = MiuixTheme.colorScheme.primary
                Canvas(Modifier.matchParentSize()) {
                    drawCircle(track)
                    val line = 1.dp.toPx()
                    drawCircle(rim, radius = size.width / 2 - line / 2, style = Stroke(line))
                    drawLine(rim, Offset(0f, center.y), Offset(size.width, center.y), line)
                    drawLine(rim, Offset(center.x, 0f), Offset(center.x, size.height), line)
                    val delta = Offset(session.vector.x, -session.vector.y) * (size.width * 0.35f)
                    drawCircle(knob, radius = size.width * 0.14f, center = center + delta)
                }
            }
        }
        Text("按住移动，松开停止", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun BoxScope.DirectionKey(
    alignment: Alignment,
    selected: Boolean,
    rotation: Float? = null,
) {
    val colors = MiuixTheme.colorScheme
    val tint = if (selected) colors.onPrimary else colors.onSecondaryContainer
    Box(
        Modifier
            .align(alignment)
            .fillMaxSize(1f / 3f)
            .padding(2.dp)
            .squircleSurface(if (selected) colors.primary else colors.secondaryContainer, themeCardRadius),
        contentAlignment = Alignment.Center,
    ) {
        if (rotation == null) {
            Text("停", color = tint, style = MiuixTheme.textStyles.headline2)
        } else {
            Icon(MiuixIcons.ChevronForward, null, Modifier.size(22.dp).rotate(rotation), tint = tint)
        }
    }
}
