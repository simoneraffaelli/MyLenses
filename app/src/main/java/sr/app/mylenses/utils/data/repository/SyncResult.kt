package sr.app.mylenses.utils.data.repository

import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.HttpException
import sr.app.mylenses.utils.log.w
import java.io.IOException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

internal enum class SyncResult {
    Success, Retry, Failure
}

internal fun isRetryable(failure: Exception): Boolean = when (failure) {
    is HttpException -> failure.code() in 500..599 || failure.code() == 408 || failure.code() == 429
    is MalformedJsonException, is SSLHandshakeException, is SSLPeerUnverifiedException -> false
    is IOException -> true
    else -> false
}

internal suspend fun attemptSync(block: suspend () -> SyncResult): SyncResult = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    currentCoroutineContext().ensureActive()
    w(failure)
    if (isRetryable(failure)) SyncResult.Retry else SyncResult.Failure
}
