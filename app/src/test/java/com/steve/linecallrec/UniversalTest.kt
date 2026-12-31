package com.steve.linecallrec

import com.steve.linecallrec.data.voip.CallCheck
import com.steve.linecallrec.data.voip.VoipAppPolicy
import com.steve.linecallrec.integrations.adb.BoundedEntryLock
import com.steve.linecallrec.integrations.adb.BoundedWork
import com.steve.linecallrec.integrations.adb.UsbDebuggingState
import com.steve.linecallrec.integrations.adb.WifiState
import com.steve.linecallrec.server.NearLeveler
import com.steve.linecallrec.services.recording.ReadinessNotice
import com.steve.linecallrec.utils.PhoneBrand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.log10
import kotlin.math.pow

class UniversalTest {
    private val rnd = Random(1)
    private val frames = 960

    private fun chunk(vararg levels: Double): ByteArray {
        val rms = 32768 * kotlin.math.sqrt(levels.sumOf { 10.0.pow(it / 10) })
        return ByteArray(frames * 2).also {
            for (i in 0 until frames) {
                val v = (rnd.nextGaussian() * rms).coerceIn(-32768.0, 32767.0).toInt()
                it[i * 2] = v.toByte(); it[i * 2 + 1] = (v shr 8).toByte()
            }
        }
    }

    private fun level(stereo: ByteArray, right: Boolean): Double {
        var sum = 0.0
        for (i in 0 until frames) {
            val at = i * 4 + if (right) 2 else 0
            val s = ((stereo[at].toInt() and 0xFF) or (stereo[at + 1].toInt() shl 8)).toShort().toInt()
            sum += s.toDouble() * s
        }
        return 10 * log10(sum / frames + 1e-9) - 20 * log10(32768.0)
    }

    /** Alternates 3 s of the user, 3 s of the other party, 1 s of nothing; returns levels over the last 20 s. */
    private fun call(l: NearLeveler, nearDb: Double, farDb: Double, floorDb: Double, leakDb: Double): DoubleArray {
        val acc = Array(3) { mutableListOf<Double>() }
        val silence = ByteArray(frames * 2)
        for (k in 0 until 2000) {
            val t = (k * 0.02) % 7
            val phase = if (t < 3) 0 else if (t < 6) 1 else 2
            val near = when (phase) { 0 -> chunk(floorDb, nearDb); 1 -> chunk(floorDb, farDb + leakDb); else -> chunk(floorDb) }
            val far = if (phase == 1) chunk(farDb) else silence
            val stereo = ByteArray(frames * 4)
            for (i in 0 until frames) {
                stereo[i * 4] = near[i * 2]; stereo[i * 4 + 1] = near[i * 2 + 1]
                stereo[i * 4 + 2] = far[i * 2]; stereo[i * 4 + 3] = far[i * 2 + 1]
            }
            val farBefore = level(stereo, true)
            l.measure(near, far, near.size)
            l.applyTo(stereo, stereo.size)
            assertEquals(farBefore, level(stereo, true), 1e-9)
            val settled = t in 0.5..2.9 || t in 3.5..5.9 || t > 6.5
            if (k > 1000 && settled) acc[phase] += level(stereo, false)
        }
        return acc.map { it.average() }.toDoubleArray()
    }

    @Test fun quietUserIsRaisedToTheOtherPartyAndLeakIsNot() {
        val l = NearLeveler(true)
        val (me, leak, room) = call(l, nearDb = -38.0, farDb = -20.0, floorDb = -70.0, leakDb = -25.0)
        assertEquals(-20.0, me, 1.5)
        assertEquals(-45.0, leak, 1.5)
        assertTrue("room $room", room < -45)
        assertTrue(l.gainDb in 15.0..20.0)
    }

    @Test fun userAlreadyLoudIsLeftAlone() {
        val (me) = call(NearLeveler(true), -19.0, -20.0, -65.0, -30.0)
        assertEquals(-19.0, me, 1.0)
    }

    @Test fun offChangesNothingButStillMeasures() {
        val l = NearLeveler(false)
        val (me) = call(l, -38.0, -20.0, -70.0, -25.0)
        assertEquals(-38.0, me, 0.5)
        assertEquals(-38.0, l.nearSpeechDb!!, 1.0)
    }

    @Test fun checkReadsTheRecordersLine() {
        val l = NearLeveler(true)
        call(l, -38.0, -20.0, -70.0, -25.0)
        val c = CallCheck.parse("sync ok | farHeard=true seconds=40 " + l.summary(), 5L)!!
        assertEquals(CallCheck.Verdict.BOTH, c.verdict)
        assertEquals(c, CallCheck.decode(c.encode()))
        val silentFar = NearLeveler(true).also { x -> repeat(600) { x.measure(chunk(-35.0 - if (it % 50 < 25) 40 else 0), ByteArray(1920), 1920) } }
        assertEquals(CallCheck.Verdict.ONLY_ME, CallCheck.parse("farHeard=false seconds=12 " + silentFar.summary(), 5L)!!.verdict)
        assertEquals(null, CallCheck.parse("sync ok", 5L))
        assertEquals(CallCheck.Verdict.NOT_STARTED, CallCheck.decode(CallCheck.notStarted(5L).encode())!!.verdict)
    }

    @Test fun onlyLineByDefault() {
        val d = VoipAppPolicy.DEFAULT_RECORDED
        assertTrue(VoipAppPolicy.shouldRecord("jp.naver.line.android", d))
        assertFalse(VoipAppPolicy.shouldRecord("com.whatsapp", d))
        assertTrue(VoipAppPolicy.shouldRecord(null, d))
        assertTrue(VoipAppPolicy.shouldRecord("com.whatsapp", VoipAppPolicy.withRecording(d, "com.whatsapp", true)))
    }

    @Test fun brands() {
        assertEquals(PhoneBrand.XIAOMI, PhoneBrand.of("Xiaomi", false))
        assertEquals(PhoneBrand.VIVO_CHINA, PhoneBrand.of("vivo", false))
        assertEquals(PhoneBrand.VIVO_OVERSEAS, PhoneBrand.of("vivo", true))
        assertEquals(PhoneBrand.OPPO, PhoneBrand.of("OnePlus", false))
        assertEquals(PhoneBrand.OTHER, PhoneBrand.of("ASUS", false))
    }

    /** A shell read that never ends (Xiaomi 14 Pro after a reboot) must give the connect lock back. */
    @Test fun deadShellReadReleasesTheConnectLock() {
        val lock = BoundedEntryLock(5_000)
        val never = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val inside = CountDownLatch(1)
        var read: String? = "not run"
        val holder = Thread {
            lock.withLockOrElse(onBusy = { }) {
                inside.countDown()
                read = BoundedWork.run("t", 300, onTimeout = { closed.countDown(); never.await() }) { never.await(); "x" }
            }
        }.apply { isDaemon = true; start() }
        assertTrue(inside.await(2, TimeUnit.SECONDS))
        assertTrue(lock.withLockOrElse(onBusy = { false }) { true })
        holder.join(1_000)
        assertEquals(null, read)
        assertTrue(closed.await(1, TimeUnit.SECONDS))
    }

    @Test fun boundedWorkReturnsResultsAndErrors() {
        assertEquals("ok", BoundedWork.run("t", 2_000) { "ok" })
        assertTrue(runCatching { BoundedWork.run<String>("t", 2_000) { throw java.io.IOException("Stream closed") } }.exceptionOrNull() is java.io.IOException)
    }

    /** Xiaomi after a restart: on Wi-Fi, no grant, Wireless debugging switched off by the phone. */
    @Test fun restartWithoutGrantAsksForTheSwitch() {
        fun notice(on: Boolean = false, grant: Boolean = false, armed: Boolean = false, wifi: WifiState = WifiState.CONNECTED, ready: Boolean = false) =
            ReadinessNotice.of(ready, true, UsbDebuggingState.ON, on, wifi, armed, grant, false, false, true)
        assertEquals(ReadinessNotice.NEEDS_WD_SWITCH, notice())
        assertEquals(ReadinessNotice.READY, notice(ready = true))
        assertEquals(ReadinessNotice.STUCK, notice(on = true))
        assertEquals(ReadinessNotice.STUCK, notice(grant = true))
        assertEquals(ReadinessNotice.STUCK, notice(armed = true))
        assertEquals(ReadinessNotice.NEEDS_WIFI_TO_RESTART, notice(wifi = WifiState.NOT_CONNECTED))
    }
}
