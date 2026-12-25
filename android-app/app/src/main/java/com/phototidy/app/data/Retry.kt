package com.phototidy.app.data

import android.util.Log
import java.io.IOException

/**
 * Retries a network call when the service is busy or the connection drops, waiting a little longer each
 * time, and stops trying a service for a while after it keeps failing, so a cloud that is down doesn't
 * make every scan crawl through timeouts.
 */
object Retry {
    private const val TAG = "PhotoTidyNet"
    const val ATTEMPTS = 3
    private const val BREAKER_FAILURES = 5
    private const val BREAKER_OPEN_MS = 60_000L

    /** An HTTP error reply; [retryAfterMs] comes from the Retry-After header when the service sent one. */
    open class HttpError(val code: Int, message: String, val retryAfterMs: Long? = null) : IOException(message)

    /** Thrown without calling the service while its circuit is open. */
    class ServiceUnavailable(service: String) : IOException("$service is not responding. Try again in a minute.")

    /** Busy (429) and server-side (5xx) replies, and dropped connections, are worth another try. */
    fun isRetryable(e: Throwable): Boolean = when (e) {
        is ServiceUnavailable -> false
        is HttpError -> e.code == 429 || e.code in 500..599
        is IOException -> true
        else -> false
    }

    /** Wait before try number [attempt] (1-based retry count): 1 s, 2 s, 4 s ... capped at 30 s, or Retry-After. */
    fun delayMs(attempt: Int, retryAfterMs: Long?): Long =
        retryAfterMs?.coerceIn(0, 30_000) ?: (1_000L shl (attempt - 1).coerceIn(0, 5)).coerceAtMost(30_000)

    /** "120" (seconds) -> ms. Date forms are ignored and fall back to the normal wait. */
    fun parseRetryAfter(value: String?): Long? = value?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.times(1000)

    private class Breaker(var failures: Int = 0, var openUntil: Long = 0)
    private val breakers = HashMap<String, Breaker>()

    @Synchronized private fun breaker(service: String) = breakers.getOrPut(service) { Breaker() }

    /** Forgets all failures (for tests). */
    @Synchronized fun reset() = breakers.clear()

    fun <T> call(
        service: String,
        now: () -> Long = System::currentTimeMillis,
        sleep: (Long) -> Unit = Thread::sleep,
        block: () -> T,
    ): T {
        val b = breaker(service)
        synchronized(this) { if (now() < b.openUntil) throw ServiceUnavailable(service) }
        var attempt = 0
        while (true) {
            try {
                val result = block()
                synchronized(this) { b.failures = 0 }
                return result
            } catch (e: Exception) {
                attempt++
                val retry = isRetryable(e)
                if (retry) synchronized(this) {
                    b.failures++
                    if (b.failures >= BREAKER_FAILURES) {
                        b.openUntil = now() + BREAKER_OPEN_MS
                        b.failures = 0
                        log("event=circuit_open service=$service for_ms=$BREAKER_OPEN_MS")
                    }
                }
                if (!retry || attempt >= ATTEMPTS || now() < b.openUntil) {
                    log("event=request_failed service=$service attempt=$attempt error=${e.javaClass.simpleName}")
                    throw e
                }
                val wait = delayMs(attempt, (e as? HttpError)?.retryAfterMs)
                log("event=retry service=$service attempt=$attempt wait_ms=$wait error=${e.javaClass.simpleName}")
                sleep(wait)
            }
        }
    }

    /** One key=value line per event, so logs are easy to filter (adb logcat -s PhotoTidyNet). */
    private fun log(line: String) {
        runCatching { Log.w(TAG, line) }
    }
}
