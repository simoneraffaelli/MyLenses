package sr.app.mylenses.ui.motion

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale

internal val LocalMotion = staticCompositionLocalOf { MotionPolicy() }

@Composable
internal fun systemMotionScale(): Float {
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    return if (ValueAnimator.areAnimatorsEnabled()) scale else 0f
}
