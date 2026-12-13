package sr.app.mylenses.ui.motion

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

internal val LocalMotion = staticCompositionLocalOf { MotionPolicy() }

@Composable
internal fun systemMotionScale(): Float {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    if (lifecycle != Lifecycle.State.RESUMED || !ValueAnimator.areAnimatorsEnabled()) return 0f
    return scale
}

// Keep the real value and accessibility node in place during the brief entrance.
@Composable
internal fun Modifier.indacoEntrance(key: Any): Modifier {
    if (!LocalMotion.current.enabled) return this
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(230)) }
    return graphicsLayer {
        val remaining = 1f - progress.value
        alpha = 1f - remaining * 0.32f
        scaleX = 1f - remaining * 0.045f
        scaleY = scaleX
    }
}
