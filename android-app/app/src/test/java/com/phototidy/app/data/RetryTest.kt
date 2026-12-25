package com.phototidy.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class RetryTest {
    private var clock = 0L
    private val waits = mutableListOf<Long>()

    private fun <T> run(service: String = "svc", block: () -> T): T =
        Retry.call(service, now = { clock }, sleep = { waits += it; clock += it }, block = block)

    @Before fun setUp() { Retry.reset(); clock = 0; waits.clear() }

    @Test fun retriesBusyAndServerErrorsThenSucceeds() {
        var calls = 0
        val result = run {
            calls++
            if (calls < 3) throw Retry.HttpError(503, "busy")
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(3, calls)
        assertEquals(listOf(1_000L, 2_000L), waits)
    }

    @Test fun doesNotRetryClientErrors() {
        var calls = 0
        try {
            run { calls++; throw Retry.HttpError(404, "missing") }
            fail()
        } catch (e: Retry.HttpError) {
            assertEquals(404, e.code)
        }
        assertEquals(1, calls)
        assertTrue(waits.isEmpty())
    }

    @Test fun honoursRetryAfter() {
        var calls = 0
        run {
            calls++
            if (calls == 1) throw Retry.HttpError(429, "slow down", Retry.parseRetryAfter("7"))
            Unit
        }
        assertEquals(listOf(7_000L), waits)
    }

    @Test fun givesUpAfterThreeTries() {
        var calls = 0
        try {
            run<Unit> { calls++; throw IOException("dropped") }
            fail()
        } catch (_: IOException) {
        }
        assertEquals(Retry.ATTEMPTS, calls)
    }

    @Test fun opensCircuitAfterRepeatedFailuresAndClosesLater() {
        repeat(2) { runCatching { run<Unit> { throw IOException("down") } } }
        var called = false
        try {
            run { called = true }
            fail()
        } catch (_: Retry.ServiceUnavailable) {
        }
        assertFalse(called)
        clock += 61_000
        run { called = true }
        assertTrue(called)
    }

    @Test fun pickerErrorsAreRetryable() {
        assertTrue(Retry.isRetryable(PickerClient.ApiException(500, "oops")))
        assertFalse(Retry.isRetryable(PickerClient.ApiException(403, "no")))
    }
}
