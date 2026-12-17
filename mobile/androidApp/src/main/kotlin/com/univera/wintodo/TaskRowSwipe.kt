package com.univera.wintodo

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class MyDaySwipe { Add, AlreadyAdded, Unavailable }

// A short, quick flick can pin a task. Deleting always needs deliberate travel.
private val DayThreshold = 48.dp
private val DayFlickDistance = 24.dp
private val DayFlickVelocityPerSecond = 400.dp
private val DeleteThreshold = 72.dp
private val SwipeReveal = 96.dp

@Composable
internal fun TaskRowSwipe(
    shape: Shape,
    enabled: Boolean,
    myDaySwipe: MyDaySwipe,
    onMyDaySwipe: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable (swipeActions: Modifier) -> Unit,
) {
    val motion = remember { RowSwipeMotion() }
    val direction by remember { derivedStateOf { motion.offset.compareTo(0f) } }
    val swipeToDay by rememberUpdatedState(onMyDaySwipe)
    val delete by rememberUpdatedState(onDelete)
    val acceptsGestures by rememberUpdatedState(enabled)
    val dayAction by rememberUpdatedState(myDaySwipe)
    val scope = rememberCoroutineScope()
    val returnMotion = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val haptics = LocalHapticFeedback.current
    val swipeTexture = LocalSwipeTexture.current
    // A database write changes busy/membership as soon as the finger lifts. Neither
    // should restart the recognizer or cancel the row's release animation.
    val gestures = Modifier.pointerInput(returnMotion, haptics, swipeTexture) {
        val dayThreshold = DayThreshold.toPx()
        val dayFlickDistance = DayFlickDistance.toPx()
        val dayFlickVelocity = DayFlickVelocityPerSecond.toPx()
        val deleteThreshold = DeleteThreshold.toPx()
        val limit = SwipeReveal.toPx()
        val velocity = VelocityTracker()
        val texture = DragTexture(swipeTexture, 10.dp.toPx(), 2.dp.toPx())
        var travel = 0f
        var origin = 0f
        var dragging = false
        var dayTicked = false
        var deleteTicked = false
        suspend fun recenter() {
            val from = motion.offset
            if (from != 0f) animate(from, 0f, animationSpec = returnMotion) { value, _ ->
                // Don't flash the opposite action if the expressive spring overshoots.
                motion.offset = value.coerceIn(minOf(0f, from), maxOf(0f, from))
            }
            motion.acknowledged = false
        }
        detectDragGestures(
            orientationLock = Orientation.Horizontal,
            onDragStart = { down, _, _ ->
                dragging = acceptsGestures
                dayTicked = false
                deleteTicked = false
                if (dragging) {
                    motion.settling?.cancel()
                    motion.acknowledged = false
                }
                travel = 0f
                origin = motion.offset
                texture.begin(down.uptimeMillis, origin)
                velocity.resetTracking()
                velocity.addPointerInputChange(down)
            },
            onDrag = { change, delta ->
                if (dragging && acceptsGestures) {
                    velocity.addPointerInputChange(change)
                    travel += delta.x
                    val previousOffset = motion.offset
                    motion.offset = (origin + travel).coerceIn(-size.width.toFloat(),
                        if (dayAction == MyDaySwipe.Unavailable) 0f else limit)
                    // One cue per action in this drag, even if the thumb wobbles across the threshold.
                    if (travel >= dayThreshold && dayAction == MyDaySwipe.Add && !dayTicked) {
                        dayTicked = true
                        texture.ready(change.uptimeMillis, motion.offset)
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    } else if (travel <= -deleteThreshold && !deleteTicked) {
                        deleteTicked = true
                        texture.ready(change.uptimeMillis, motion.offset)
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    } else if (change.type == PointerType.Touch && motion.offset != previousOffset &&
                        (travel < 0f || dayAction == MyDaySwipe.Add)) {
                        texture.move(change.uptimeMillis, motion.offset, abs(travel),
                            if (travel < 0f) deleteThreshold else dayThreshold)
                    }
                }
            },
            onDragCancel = { if (dragging) motion.settling = scope.launch { recenter() } },
            onDragEnd = { up ->
                velocity.addPointerInputChange(up)
                val pin = dayAction != MyDaySwipe.Unavailable && (travel >= dayThreshold ||
                    (travel >= dayFlickDistance && velocity.calculateVelocity().x >= dayFlickVelocity))
                if (dragging) when {
                    acceptsGestures && pin -> {
                        // A velocity-only flick gets just the post-save confirmation.
                        motion.acknowledged = true
                        swipeToDay() // Commit on release; animation is presentation only.
                        motion.settling = scope.launch {
                            animate(motion.offset, limit, animationSpec = tween(100)) { value, _ -> motion.offset = value }
                            recenter()
                        }
                    }
                    acceptsGestures && travel <= -deleteThreshold -> {
                        val exit = -size.width.toFloat()
                        delete()
                        motion.settling = scope.launch {
                            animate(motion.offset, exit, animationSpec = tween(200, easing = FastOutLinearInEasing)) { value, _ ->
                                motion.offset = value
                            }
                            // On successful deletion LazyColumn fades the outgoing layer.
                            // If the write failed (or was undone), restore the surviving row.
                            snapshotFlow { acceptsGestures }.first { it }
                            recenter()
                        }
                    }
                    else -> motion.settling = scope.launch { recenter() }
                }
            },
        )
    }
    val addLabel = stringResource(R.string.add_to_my_day)
    val deleteLabel = stringResource(R.string.delete)
    val actions = if (!enabled) Modifier else Modifier.semantics {
        customActions = buildList {
            if (myDaySwipe == MyDaySwipe.Add) add(CustomAccessibilityAction(addLabel) { onMyDaySwipe(); true })
            add(CustomAccessibilityAction(deleteLabel) { onDelete(); true })
        }
    }
    Box(Modifier.fillMaxWidth().clip(shape).then(gestures)) {
        // Keep the physical directions in RTL, including which edge reveals each action.
        if (direction != 0) {
            val isAdd = direction > 0
            val colors = MaterialTheme.colorScheme
            Box(Modifier.matchParentSize().clearAndSetSemantics {}
                .background(if (isAdd) colors.primaryContainer else colors.errorContainer),
                contentAlignment = if (isAdd) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight) {
                CompositionLocalProvider(LocalContentColor provides if (isAdd) colors.onPrimaryContainer else colors.onErrorContainer) {
                    Column(Modifier.width(SwipeReveal).absoluteOffset {
                        // Center the affordance in the exposed area, even on a short thumb swipe.
                        val shift = (SwipeReveal.toPx() - abs(motion.offset)).coerceAtLeast(0f) / 2f
                        IntOffset((if (isAdd) -shift else shift).roundToInt(), 0)
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        val already = isAdd && (motion.acknowledged || myDaySwipe == MyDaySwipe.AlreadyAdded)
                        Glyph(if (!isAdd) R.drawable.ic_delete else if (already) R.drawable.ic_check else R.drawable.ic_day,
                            Modifier.size(24.dp))
                        Text(if (!isAdd) deleteLabel else stringResource(if (already) R.string.swipe_in_my_day else R.string.my_day),
                            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Box(Modifier.absoluteOffset { IntOffset(motion.offset.roundToInt(), 0) }) { content(actions) }
    }
}

private class RowSwipeMotion {
    var offset by mutableFloatStateOf(0f)
    var acknowledged by mutableStateOf(false)
    var settling: Job? = null
}

// Pulse from real pointer moves only: holding still, lifting and the row's return spring
// cannot sustain a buzz. Sparse input never produces a burst of catch-up pulses.
private class DragTexture(
    private val output: SwipeTexture,
    private val deadZone: Float,
    private val minMotion: Float,
) {
    private var nextPulseAt = 0L
    private var lastPosition = 0f

    fun begin(time: Long, position: Float) {
        nextPulseAt = time + 64 // Leave a quick flick to its single result haptic.
        lastPosition = position
    }

    fun ready(time: Long, position: Float) {
        nextPulseAt = time + 72 // Let the distinct readiness click finish.
        lastPosition = position
    }

    fun move(time: Long, position: Float, travel: Float, threshold: Float) {
        if (time < nextPulseAt || travel <= deadZone || abs(position - lastPosition) < minMotion) return
        val progress = ((travel - deadZone) / (threshold - deadZone)).coerceIn(0f, 1f)
        output.pulse(progress)
        lastPosition = position
        nextPulseAt = time + maxOf(output.minIntervalMillis, (60 - 32 * progress).roundToInt())
    }
}
