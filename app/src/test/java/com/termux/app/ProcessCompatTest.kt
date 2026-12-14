package com.termux.app

import android.os.Build
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 28])
class ProcessCompatTest {
    private class FakeProcess(running: Boolean, val code: Int = 0) : Process() {
        private val finished = CountDownLatch(if (running) 1 else 0)
        private val output = ByteArrayInputStream("version 1.2.3\nmore details".toByteArray())
        var forced = false
        override fun getInputStream() = output
        override fun getErrorStream() = ByteArrayInputStream(ByteArray(0))
        override fun getOutputStream() = ByteArrayOutputStream()
        override fun waitFor(): Int {
            finished.await()
            return code
        }
        override fun exitValue(): Int {
            if (isAlive) throw IllegalThreadStateException()
            return code
        }
        override fun isAlive() = finished.count > 0
        override fun destroy() {
            finished.countDown()
        }
        override fun destroyForcibly(): Process {
            forced = true
            destroy()
            return this
        }
    }

    @Test
    fun cancellationUsesSupportedMethod() {
        val proc = FakeProcess(true)
        proc.stopIfRunning()
        assertFalse(proc.isAlive)
        assertEquals(Build.VERSION.SDK_INT >= 26, proc.forced)
    }

    @Test(timeout = 5000)
    fun stalledProbeIsStopped() = runBlocking {
        val proc = FakeProcess(true)
        assertNull(AntigravityResourceMonitor.readVersionOutput(proc, timeoutMs = 100))
        assertFalse(proc.isAlive)
    }

    @Test
    fun onlySuccessfulProbeReturnsFirstLine() = runBlocking {
        assertEquals("version 1.2.3", AntigravityResourceMonitor.readVersionOutput(FakeProcess(false)))
        assertNull(AntigravityResourceMonitor.readVersionOutput(FakeProcess(false, code = 1)))
    }
}
