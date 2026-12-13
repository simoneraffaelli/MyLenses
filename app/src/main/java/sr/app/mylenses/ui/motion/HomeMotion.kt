package sr.app.mylenses.ui.motion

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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal enum class Artwork { Orb, Left, Right }

@Stable
internal class HomeMotion {
    private val visible = mutableSetOf<Artwork>()
    var inViewport by mutableStateOf(false)
        private set
    var frame by mutableStateOf(MotionFrame())
        private set
    private var engine: MotionEngine? = null

    fun visible(part: Artwork, shown: Boolean) {
        if (shown) visible.add(part) else visible.remove(part)
        inViewport = visible.isNotEmpty()
    }

    fun touch(x: Float, y: Float, down: Boolean) {
        engine?.touch(x, y, down)
    }

    fun release() {
        engine?.release()
    }

    // One session per visible Home. Never put frame state into the screen ViewModel.
    suspend fun run(
        policy: MotionPolicy,
        source: TiltSource,
        nextFrame: suspend () -> Long = { withFrameNanos { it } }
    ) {
        if (!policy.enabled || !inViewport) return
        val current = MotionEngine()
        engine = current
        var unregister: (() -> Unit)? = null
        try {
            if (policy.tilt) unregister = source.listen { current.sensor = it }
            var last = nextFrame()
            while (currentCoroutineContext().isActive && inViewport) {
                // Yield between samples instead of scheduling a callback for every refresh.
                delay(if (current.reactive) 27L else 78L)
                val now = nextFrame()
                if (!inViewport) break
                frame = current.advance((now - last) * 1e-9f / policy.scale)
                last = now
            }
        } finally {
            unregister?.invoke()
            engine = null
            frame = MotionFrame()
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
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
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
    return onVisibilityChanged(minFractionVisible = 0f, callback = visible)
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
