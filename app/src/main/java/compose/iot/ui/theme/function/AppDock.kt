// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (GlassDock.kt, Appearance.kt, MainActivity.kt) — GPL-3.0
package compose.iot.ui.theme.function

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.iot.ui.theme.LocalAppearance
import compose.iot.ui.theme.LocalEffectsSupported
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.NavigationBar as MiNavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults as MiNavigationBarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBarItem as MiNavigationBarItem

@Composable
internal fun AppDock(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val appearance = LocalAppearance.current
    val mi = appearance.miuix
    val source = if (appearance.blur && LocalEffectsSupported.current) backdrop else null
    val floating = appearance.floating
    val liquid = floating && appearance.glass && source != null
    val dark = isSystemInDarkTheme()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = MaterialTheme.colorScheme
    val surface = if (mi) MiuixTheme.colorScheme.surfaceContainer else colors.surfaceContainer
    val tint =
        surface.copy(
            alpha =
                when {
                    source == null -> 1f
                    liquid -> if (dark) .60f else .54f
                    else -> .82f
                },
        )
    val haptics = LocalHapticFeedback.current
    val current = rememberUpdatedState(selected)
    val select =
        rememberUpdatedState<(Tab) -> Unit> { tab ->
            if (tab != selected) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(tab)
            }
        }
    val bottom = if (preview) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        if (!floating) {
            val bar =
                Modifier
                    .fillMaxWidth()
                    .dockSurface(source, RectangleShape, tint)
                    .then(bottom)
                    .dockGestures(null, rtl, current, select)
            if (mi) {
                val itemColors =
                    MiNavigationBarDefaults.navigationBarItemColors(
                        unselectedContentColor = MiuixTheme.colorScheme.onSurface,
                        selectedContentColor = MiuixTheme.colorScheme.primary,
                    )
                MiNavigationBar(
                    modifier = bar,
                    color = Color.Transparent,
                    showDivider = false,
                    defaultWindowInsetsPadding = false,
                ) {
                    Tab.entries.forEach { tab ->
                        MiNavigationBarItem(
                            selected = selected == tab,
                            onClick = { select.value(tab) },
                            icon = tab.icon,
                            label = tab.label,
                            colors = itemColors,
                        )
                    }
                }
            } else {
                NavigationBar(modifier = bar, containerColor = Color.Transparent, windowInsets = WindowInsets(0)) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selected == tab,
                            onClick = { select.value(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            return@Box
        }

        val scope = rememberCoroutineScope()
        val animator = remember(scope) { DockAnimator(selected, scope) }
        val motion = animator.motion
        LaunchedEffect(selected) {
            if (!motion.held && motion.target != selected.ordinal.toFloat()) animator.settle(selected)
        }
        val gap =
            when {
                preview -> 0.dp
                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() > 0.dp -> 8.dp
                else -> 28.dp
            }
        val labelHeight = with(LocalDensity.current) { 14.sp.toDp() }
        val maxSlot = maxOf(76.dp, with(LocalDensity.current) { 33.sp.toDp() } + 16.dp)
        val primary = if (mi) MiuixTheme.colorScheme.primary else colors.primary
        val normalInk = if (mi) MiuixTheme.colorScheme.onSurface else colors.onSurface
        val accentInk = primary.copy(alpha = if (source == null) .87f else .68f).compositeOver(normalInk)
        val idle = if (source != null) normalInk.copy(.10f) else primary.copy(if (mi) .12f else .16f)
        val edge =
            if (liquid) {
                val rim =
                    remember(dark) {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(if (dark) .32f else .76f),
                                Color.White.copy(.035f),
                                Color.White.copy(if (dark) .15f else .34f),
                            ),
                        )
                    }
                Modifier.border(1.dp, rim, CircleShape)
            } else {
                Modifier
            }
        Box(
            bottom
                .padding(horizontal = if (preview) 12.dp else 20.dp)
                .padding(bottom = gap)
                .widthIn(max = maxSlot * Tab.entries.size + 8.dp)
                .fillMaxWidth()
                .height(maxOf(64.dp, 50.dp + labelHeight))
                .shadow(
                    9.dp,
                    CircleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(.24f),
                    spotColor = Color.Black.copy(.24f),
                ),
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .dockSurface(source, CircleShape, tint, liquid) {
                        val s = 1f + motion.pressure * (if (liquid) 16.dp else 5.dp).toPx() / size.width.coerceAtLeast(1f)
                        scaleX = s
                        scaleY = s
                        translationX = 4.dp.toPx() * motion.translation * if (rtl) -1f else 1f
                    }.then(edge),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .dockGestures(animator, rtl, current, select)
                    .graphicsLayer { translationX = 4.dp.toPx() * motion.translation * if (rtl) -1f else 1f }
                    .drawBehind {
                        val p = if (liquid) motion.pressure.coerceIn(0f, 1f) else 0f
                        if (p < 1f) drawCapsule(motion, liquid, rtl, idle.copy(alpha = idle.alpha * (1f - p)))
                    },
            ) {
                if (liquid) {
                    DockLens(
                        source,
                        motion,
                        rtl,
                        dark,
                        tint,
                        accentInk,
                        Modifier.fillMaxHeight().fillMaxWidth(1f / Tab.entries.size).align(Alignment.CenterStart),
                    )
                }
                // Recolor the existing glyphs inside the animated lens, without a second
                // icon/text tree or duplicate accessibility nodes. Isolate the mask from the scene.
                Row(
                    Modifier
                        .fillMaxSize()
                        .selectableGroup()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawCapsule(motion, liquid, rtl, accentInk, BlendMode.SrcAtop)
                        },
                ) {
                    Tab.entries.forEach { tab ->
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                // The moving lens provides feedback; the tint mask would also color a ripple.
                                .selectable(
                                    selected = selected == tab,
                                    interactionSource = null,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { select.value(tab) },
                                )
                                .graphicsLayer {
                                    val overlap = (1f - abs(motion.position - tab.ordinal)).coerceAtLeast(0f)
                                    val s = 1f + overlap * motion.pressure * if (liquid) .20f else .055f
                                    scaleX = s
                                    scaleY = s
                                },
                            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(tab.icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = normalInk)
                            Text(
                                tab.label,
                                color = normalInk,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawCapsule(
    motion: DockMotion,
    liquid: Boolean,
    rtl: Boolean,
    color: Color,
    blendMode: BlendMode = BlendMode.SrcOver,
) {
    val width = size.width / Tab.entries.size * motion.lensWidth(liquid)
    val height = size.height * motion.lensHeight(liquid)
    val origin = Offset(size.width * motion.fraction(rtl) - width / 2, (size.height - height) / 2)
    drawRoundRect(color, origin, Size(width, height), CornerRadius(height / 2), blendMode = blendMode)
}

private class DockAnimator(
    initial: Tab,
    private val scope: CoroutineScope,
) {
    val motion = DockMotion(initial.ordinal)
    private val scale = scope.coroutineContext[MotionDurationScale]
    private var runner: Job? = null

    fun settle(tab: Tab) {
        motion.settle(tab.ordinal)
        wake()
    }

    fun wake() {
        if (runner?.isActive == true) return
        runner =
            scope.launch {
                var previous = 0L
                do {
                    val now = withFrameNanos { it }
                    val seconds = if (previous == 0L) 1f / 120f else ((now - previous) / 1e9f).coerceIn(.001f, .06f)
                    previous = now
                    val factor = scale?.scaleFactor ?: 1f
                    if (factor == 0f) {
                        motion.snapToTarget()
                        return@launch
                    }
                    val more = motion.tick(seconds / factor)
                } while (more)
            }
    }
}

private fun Modifier.dockGestures(
    animator: DockAnimator?,
    rtl: Boolean,
    current: State<Tab>,
    select: State<(Tab) -> Unit>,
): Modifier =
    pointerInput(animator, rtl) {
        val motion = animator?.motion
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            if (currentEvent.changes.size != 1) {
                discardDockGesture()
                return@awaitEachGesture
            }
            val slot = size.width.coerceAtLeast(1).toFloat() / Tab.entries.size
            val last = Tab.entries.lastIndex
            val index = (down.position.x / slot).toInt().coerceIn(0, last)
            motion?.down(if (rtl) last - index else index)
            animator?.wake()
            var dragging = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull()
                    if (change == null || change.id != down.id || change.isConsumed) break
                    val dx = abs(change.position.x - down.position.x)
                    val dy = abs(change.position.y - down.position.y)
                    val slop = viewConfiguration.touchSlop
                    if (change.position.y < 0f || change.position.y > size.height) break
                    if (!dragging && dy > slop && dy >= dx) break
                    if (!dragging && dx > slop && dx > dy) {
                        if (motion == null) break
                        dragging = true
                    }
                    if (dragging && animator != null) {
                        change.consume()
                        val at = change.position.x / slot - .5f
                        animator.motion.dragTo(if (rtl) last - at else at)
                        animator.wake()
                        if (!change.pressed) {
                            select.value(Tab.entries[animator.motion.target.roundToInt()])
                            return@awaitEachGesture
                        }
                    } else {
                        // Let the native selectable handle taps, keyboard and accessibility actions.
                        if (!change.pressed) return@awaitEachGesture
                        awaitPointerEvent(PointerEventPass.Final)
                        if (change.isConsumed) break
                    }
                }
            } finally {
                animator?.settle(current.value)
            }
            discardDockGesture()
        }
    }

/** Reject every click from a cancelled pointer stream, but leave movement for parent scrolling. */
private suspend fun AwaitPointerEventScope.discardDockGesture() {
    while (true) {
        val changes = currentEvent.changes
        changes.forEach { if (it.pressed != it.previousPressed) it.consume() }
        if (changes.none { it.pressed }) return
        awaitPointerEvent(PointerEventPass.Initial)
    }
}
