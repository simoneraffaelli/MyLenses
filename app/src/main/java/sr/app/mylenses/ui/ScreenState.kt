package sr.app.mylenses.ui

import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import sr.app.mylenses.utils.log.w

internal fun <T> Fragment.collectState(
    state: StateFlow<T>,
    minimumState: Lifecycle.State = Lifecycle.State.STARTED,
    render: (T) -> Unit
) {
    val owner = viewLifecycleOwner
    owner.lifecycleScope.launch {
        owner.repeatOnLifecycle(minimumState) { state.collect { render(it) } }
    }
}

internal suspend fun attemptWrite(block: suspend () -> Boolean): Boolean = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    w(failure)
    false
}
