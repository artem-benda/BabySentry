package com.bendaai.babysentry.ui.components

import com.bendaai.babysentry.Strings
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalMotion = compositionLocalOf { true }

@Composable
internal fun MotionProvider(enabled: Boolean, content: @Composable () -> Unit) {
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    CompositionLocalProvider(LocalMotion provides (enabled && scale > 0f), content = content)
}

internal fun pageTransition(enabled: Boolean, direction: Int): ContentTransform {
    if (!enabled) return EnterTransition.None togetherWith ExitTransition.None
    val enter = fadeIn(tween(195, easing = LinearOutSlowInEasing)) + slideInHorizontally(
        tween(
            300,
            easing = LinearOutSlowInEasing
        )
    ) {
        direction * it / 12
    }
    val exit = fadeOut(tween(155)) + slideOutHorizontally(tween(170)) { -direction * it / 20 }
    return enter togetherWith exit
}

// Read the returned state at draw time. A timer tick never restarts an entrance.
@Composable
internal fun revealProgress(
    key: Any?,
    duration: Int = 350,
    delay: Int = 0,
    easing: Easing = LinearOutSlowInEasing,
): State<Float> {
    val enabled = LocalMotion.current
    val progress = remember(key, enabled) { Animatable(if (enabled) 0f else 1f) }
    LaunchedEffect(progress) {
        if (enabled) progress.animateTo(1f, tween(duration, delay, easing))
    }
    return progress.asState()
}

@Composable
internal fun Modifier.appear(
    key: Any? = Unit,
    delay: Int = 0,
    distance: Dp = 12.dp,
    initialAlpha: Float = 0f,
): Modifier {
    if (!LocalMotion.current) return this
    val progress = revealProgress(key, 300, delay)
    return graphicsLayer {
        alpha = initialAlpha + progress.value * (1f - initialAlpha)
        translationY = distance.toPx() * (1f - progress.value)
    }
}

@Composable
internal fun Modifier.resizeSmoothly(): Modifier =
    if (LocalMotion.current) animateContentSize(tween(240, easing = FastOutSlowInEasing)) else this

@Composable
internal fun Reveal(
    visible: Boolean,
    spacing: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val enabled = LocalMotion.current
    AnimatedVisibility(
        visible,
        enter = if (enabled) expandVertically(tween(260), Alignment.Top) + fadeIn(tween(190, 50))
        else EnterTransition.None,
        exit = if (enabled) shrinkVertically(tween(200), Alignment.Top) + fadeOut(tween(140))
        else ExitTransition.None,
    ) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content
        )
    }
}

@Composable
internal fun <T> ChangingText(value: T, content: @Composable (T) -> Unit) {
    if (!LocalMotion.current) {
        content(value)
        return
    }
    AnimatedContent(
        value,
        transitionSpec = {
            (fadeIn(tween(180, 65)) + slideInVertically(tween(240)) { it / 4 }) togetherWith
                    (fadeOut(tween(100)) + slideOutVertically(tween(145)) { -it / 4 })
        },
        label = Strings.metricChange,
    ) { content(it) }
}
