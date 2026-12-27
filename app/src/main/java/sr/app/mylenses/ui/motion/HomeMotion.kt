package sr.app.mylenses.ui.motion

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

internal enum class Artwork { Orb, Left, Right }

@Stable
internal class HomeMotion {
    private val visible = mutableSetOf<Artwork>()
    var inViewport by mutableStateOf(false)
        private set
    var frame by mutableStateOf(MotionFrame())
        private set
    var orbFrame by mutableStateOf(SetaFrame())
        private set
    private val engine = MotionEngine()
    private val seta = SetaMotion()

    fun visible(part: Artwork, shown: Boolean) {
        if (shown) visible.add(part) else visible.remove(part)
        inViewport = visible.isNotEmpty()
    }

    fun touch(x: Float, y: Float, down: Boolean) {
        engine.touch(x, y)
        if (down && Artwork.Orb in visible) seta.press()
    }

    fun release() {
        engine.release()
    }

    // Keep the pose across pauses, but never integrate time spent off screen.
    suspend fun run(
        policy: MotionPolicy,
        source: TiltSource,
        nextFrame: suspend () -> Long = { withInfiniteAnimationFrameNanos { it } }
    ) {
        if (!policy.enabled || !inViewport) return
        var unregister: (() -> Unit)? = null
        try {
            if (policy.tilt) unregister = source.listen { engine.sensor = it }
            var last = nextFrame()
            while (currentCoroutineContext().isActive && inViewport) {
                val now = nextFrame()
                if (!inViewport) break
                val nanos = now - last
                frame = engine.advance(nanos * 1e-9f / policy.scale)
                if (Artwork.Orb in visible) {
                    seta.advance(nanos, policy.scale, engine.target)?.let { orbFrame = it }
                }
                last = now
            }
        } finally {
            unregister?.invoke()
            engine.release()
            engine.sensor = Tilt()
        }
    }
}

@Composable
internal fun rememberHomeMotion(): HomeMotion {
    val policy = LocalMotion.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    val motion = remember { HomeMotion() }
    if (policy.enabled && motion.inViewport) {
        LaunchedEffect(motion, lifecycle, view, policy) {
            val phone = PhoneTilt(view)
            // Navigation keeps the underlying scene STARTED while a sheet is on top.
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                motion.run(policy, phone)
            }
        }
    }
    return motion
}

@Composable
internal fun Modifier.motionTarget(motion: HomeMotion, part: Artwork): Modifier {
    DisposableEffect(motion, part) {
        onDispose { motion.visible(part, false) }
    }
    val visible = remember(motion, part) { { shown: Boolean -> motion.visible(part, shown) } }
    // Invalidate only the animated drawing, not the surrounding Home content.
    return onVisibilityChanged(minFractionVisible = 0f, callback = visible).graphicsLayer()
}

// Observe the gesture after the scroll container, without consuming events or claiming a click.
@Composable
internal fun Modifier.motionTouch(motion: HomeMotion, orb: Boolean): Modifier {
    if (!LocalMotion.current.enabled) return this
    return pointerInput(motion, orb) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (size.width == 0 || size.height == 0) return@awaitEachGesture
            fun nudge(x: Float, y: Float, start: Boolean) {
                motion.touch(
                    (x / size.width - 0.5f) * if (orb) 2.45f else 1.55f,
                    (y / size.height - 0.5f) * if (orb) 2.35f else 0.65f,
                    start
                )
            }
            nudge(down.position.x, down.position.y, true)
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Final).changes.singleOrNull() ?: break
                    if (!change.pressed || change.isConsumed || change.id != down.id) break
                    nudge(change.position.x, change.position.y, false)
                }
            } finally {
                motion.release()
            }
        }
    }
}
