package com.univera.wintodo

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent

// A departing entry can still receive a tap or a completed write while NavDisplay animates it out.
internal fun MutableList<NavKey>.openFrom(source: NavKey, destination: NavKey) {
    if (lastOrNull() == source) add(destination)
}

internal fun MutableList<NavKey>.backFrom(source: NavKey) {
    if (size > 1 && last() == source) removeAt(lastIndex)
}

internal fun MutableList<NavKey>.openReminder(home: NavKey, owner: NavKey, task: NavKey) {
    if (lastOrNull() == task) return
    if (lastOrNull() == home) add(owner)
    // Keep the screen the user was editing so Back can return to its draft.
    remove(task)
    add(task)
}

private const val OpenMillis = 260
private const val BackMillis = 210

@Composable
internal fun OrganizerNavigation(stack: NavBackStack<NavKey>, entryProvider: (NavKey) -> NavEntry<NavKey>) {
    val travel = with(LocalDensity.current) { 32.dp.roundToPx() }
    val towardEnd = if (LocalLayoutDirection.current == LayoutDirection.Ltr) travel else -travel
    // Predictive Back seeks its transition directly, even when timed animations are disabled.
    val motionEnabled = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f

    NavDisplay(
        backStack = stack,
        onBack = { stack.backFrom(stack.last()) },
        transitionSpec = {
            if (!motionEnabled) EnterTransition.None togetherWith ExitTransition.None
            else (slideInHorizontally(tween(OpenMillis, easing = LinearOutSlowInEasing)) { towardEnd } +
                fadeIn(tween(OpenMillis, easing = LinearOutSlowInEasing))) togetherWith ExitTransition.KeepUntilTransitionsFinished
        },
        popTransitionSpec = { revealPrevious(towardEnd, motionEnabled) },
        predictivePopTransitionSpec = { edge ->
            val awayFromEdge = when (edge) {
                NavigationEvent.EDGE_LEFT -> travel
                NavigationEvent.EDGE_RIGHT -> -travel
                else -> towardEnd
            }
            revealPrevious(awayFromEdge, motionEnabled)
        },
        entryProvider = entryProvider,
    )
}

private fun revealPrevious(offset: Int, motionEnabled: Boolean) = EnterTransition.None togetherWith
    if (!motionEnabled) ExitTransition.None
    else slideOutHorizontally(tween(BackMillis, easing = FastOutLinearInEasing)) { offset } +
        fadeOut(tween(BackMillis))
