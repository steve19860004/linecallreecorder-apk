package com.steve.linecallrec.server

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.steve.linecallrec.data.voip.CallCheck
import com.steve.linecallrec.integrations.scrcpy.ScrcpyAudioCodec
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * CI only (debug build): runs the real app-call recorder as the shell user, the way the daemon does, while a
 * voice-like signal plays on the stream a calling app uses. Prints what was recorded.
 */
object CallSimulation {
    private const val RATE = 48_000
    private const val SECONDS = 14

    @JvmStatic
    fun main(args: Array<String>) {
        Looper.prepareMainLooper()
        BypassedAudioRecord.isForced = args.getOrNull(1) == "bypass"
        Thread {
            runCatching { simulate(File(args[0])) }.onFailure { println("SIM error=$it"); it.printStackTrace(System.out) }
            System.exit(0)
        }.start()
        Looper.loop()
    }

    private fun simulate(out: File) {
        println("SIM sdk=${android.os.Build.VERSION.SDK_INT} selftest ${CaptureSelfTest.run()}")
        // The policy is registered before the call begins, as in the app.
        println("SIM armed=${VoipAudioPolicy.arm()}")
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setBufferSizeInBytes(RATE).build()
        track.play()
        val fd = ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE)
        val session = VoipCaptureSession(ScrcpyAudioCodec.OPUS, 24_000, fd)
        session.start()
        // 1.5 s talking, 1.5 s quiet.
        val chunk = ShortArray(RATE / 10)
        for (tenth in 0 until SECONDS * 10) {
            val isTalking = (tenth / 15) % 2 == 0
            for (i in chunk.indices) {
                val t = (tenth * chunk.size + i).toDouble() / RATE
                chunk[i] = if (!isTalking) 0 else ((sin(2 * PI * 220 * t) + sin(2 * PI * 660 * t)) * 3500 * (1 + sin(2 * PI * 4 * t)) / 2).toInt().toShort()
            }
            track.write(chunk, 0, chunk.size)
        }
        session.stop()
        track.stop(); track.release()
        val line = session.captureDiagnostics()
        println("SIM farHeard=${session.farPartyHeard} bytes=${out.length()}")
        println("SIM check=${CallCheck.parse(line, 0L)}")
    }
}
