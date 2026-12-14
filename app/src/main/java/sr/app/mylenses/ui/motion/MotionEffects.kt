package sr.app.mylenses.ui.motion

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale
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
