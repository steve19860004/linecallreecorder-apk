/*
 * LineCallRecorder: a fork of CallVault (GPLv3)
 *  Copyright (C) 2026-present steve19860004
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.server

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Brings the user's own voice up to the level of the other party in an app call.
 *
 * The far side is the finished digital voice the calling app plays, near full level. The near side is the bare
 * microphone: no gain control is applied to it, so it lands 10-25 dB lower and the user sounds far away in
 * their own recording. This measures how loud each side's SPEECH is and applies the difference to the near side.
 *
 * It must not turn up everything the microphone hears:
 *  - room noise: the gain is capped so the noise floor stays low, and never adapts to a chunk that is not speech;
 *  - the far voice leaking from the speaker into the mic: while the far side talks and the mic hears no more
 *    than the usual leak, the gain drops back to 0 dB;
 *  - sudden loud speech: samples near full scale are rounded off rather than clipped.
 *
 * Also keeps the levels the "did both sides record?" check reads. Pure arithmetic, no Android types, so the JVM
 * tests can run it. Not thread-safe: only the capture loop touches it.
 *
 * @param enabled false measures only and changes no audio.
 */
class NearLeveler(private val enabled: Boolean, chunkMs: Double = 20.0) {

    private val perSecond = chunkMs / 1000.0

    private var nearFloorDb = -60.0
    private var nearSpeechPower = 0.0
    private var farSpeechPower = 0.0
    private var farHeldDb = SILENT_DB
    /** Near level minus far level while only the far side talks: how much of it leaks into the mic. */
    private var leakDb = INITIAL_LEAK_DB
    private var wantedDb = INITIAL_GAIN_DB
    private var appliedDb = if (enabled) INITIAL_GAIN_DB else 0.0

    /** Chunks judged to be speech on each side. */
    var nearSpeechChunks = 0
        private set
    var farSpeechChunks = 0
        private set

    /** Typical speech level as captured, before any gain; null until that side has spoken. */
    val nearSpeechDb: Double? get() = if (nearSpeechChunks == 0) null else powerDb(nearSpeechPower)
    val farSpeechDb: Double? get() = if (farSpeechChunks == 0) null else powerDb(farSpeechPower)
    val gainDb: Double get() = if (enabled) wantedDb else 0.0

    /**
     * Measures one chunk of each side. [near] and [far] are the same stretch of time, mono PCM-16 LE.
     * Call before [applyTo] for the same chunk.
     */
    fun measure(near: ByteArray, far: ByteArray, len: Int) {
        val nearDb = rmsDb(near, len)
        val farDb = rmsDb(far, len)
        // The leak arrives tens of ms after the far voice, so the far level is held for a moment.
        farHeldDb = max(farDb, farHeldDb - FAR_HOLD_DECAY_DB_PER_S * perSecond)
        val isFarActive = farHeldDb > FAR_ACTIVE_DB

        if (nearDb > SILENT_DB + 1) {
            nearFloorDb = if (nearDb < nearFloorDb) nearFloorDb + (nearDb - nearFloorDb) * 0.2
            else min(nearFloorDb + FLOOR_RISE_DB_PER_S * perSecond, nearDb)
        }
        val isNearLoud = nearDb > max(nearFloorDb + SPEECH_OVER_FLOOR_DB, MIN_SPEECH_DB)

        if (farDb > FAR_ACTIVE_DB) {
            farSpeechPower = smooth(farSpeechPower, dbPower(farDb), farSpeechChunks)
            farSpeechChunks++
        }

        val isUserSpeaking: Boolean
        if (isFarActive) {
            val ratio = nearDb - farHeldDb
            isUserSpeaking = isNearLoud && ratio > leakDb + OVER_LEAK_DB
            // Settles near the upper part of what the leak does; the user talking over it moves it only slowly.
            leakDb = (leakDb + if (ratio > leakDb) LEAK_UP_DB else -LEAK_DOWN_DB).coerceIn(-60.0, 0.0)
        } else {
            isUserSpeaking = isNearLoud
        }

        // Learned only from the user alone: over a talking far side the mic holds a mixture.
        if (isNearLoud && !isFarActive) {
            nearSpeechPower = smooth(nearSpeechPower, dbPower(nearDb), nearSpeechChunks)
            nearSpeechChunks++
        }

        if (!enabled) return
        val speech = nearSpeechDb
        if (speech != null && nearSpeechChunks >= MIN_CHUNKS_TO_TRUST) {
            val target = (farSpeechDb ?: DEFAULT_TARGET_DB).coerceIn(MIN_TARGET_DB, MAX_TARGET_DB)
            val noiseCap = max(MIN_NOISE_CAP_DB, MAX_NOISE_DB - nearFloorDb)
            val ideal = (target - speech).coerceIn(0.0, min(MAX_GAIN_DB, noiseCap))
            wantedDb = approach(wantedDb, ideal, ADAPT_UP_DB_PER_S * perSecond, ADAPT_DOWN_DB_PER_S * perSecond)
        }
        val now = if (isFarActive && !isUserSpeaking) 0.0 else wantedDb
        nextDb = approach(appliedDb, now, OPEN_DB_PER_S * perSecond, CLOSE_DB_PER_S * perSecond)
    }

    private var nextDb = appliedDb

    /**
     * Applies the gain to every second sample of [stereo] (the left, near one), gliding from the last chunk's
     * gain to this one's so a change is never a click.
     */
    fun applyTo(stereo: ByteArray, len: Int) {
        if (!enabled) return
        val frames = len / 4
        if (frames == 0) return
        val from = gainOf(appliedDb)
        val to = gainOf(nextDb)
        appliedDb = nextDb
        if (from == 1.0 && to == 1.0) return
        for (i in 0 until frames) {
            val at = i * 4
            val s = ((stereo[at].toInt() and 0xFF) or (stereo[at + 1].toInt() shl 8)).toShort().toInt()
            val g = from + (to - from) * i / frames
            val v = softLimit(s * g)
            stereo[at] = (v and 0xFF).toByte()
            stereo[at + 1] = ((v shr 8) and 0xFF).toByte()
        }
    }

    /** One line for the log and for the app's check: parsed by `CallCheck.parse`. */
    fun summary(): String = "levels near=${fmt(nearSpeechDb)} far=${fmt(farSpeechDb)} gain=${fmt(gainDb)} " +
        "nearChunks=$nearSpeechChunks farChunks=$farSpeechChunks"

    private fun fmt(db: Double?): String = if (db == null) "none" else String.format(java.util.Locale.ROOT, "%.1f", db)

    private fun smooth(old: Double, new: Double, seen: Int): Double {
        // A plain average at first, then a window of about two seconds of speech.
        val weight = max(1.0 / (seen + 1), SPEECH_WEIGHT)
        return old + (new - old) * weight
    }

    companion object {
        private const val SILENT_DB = -96.0
        private const val FAR_ACTIVE_DB = -45.0
        private const val MIN_SPEECH_DB = -62.0
        private const val SPEECH_OVER_FLOOR_DB = 10.0
        private const val FLOOR_RISE_DB_PER_S = 1.0
        private const val FAR_HOLD_DECAY_DB_PER_S = 80.0
        private const val INITIAL_LEAK_DB = -12.0
        private const val OVER_LEAK_DB = 6.0
        private const val LEAK_UP_DB = 0.2
        private const val LEAK_DOWN_DB = 0.1
        private const val SPEECH_WEIGHT = 0.01
        private const val MIN_CHUNKS_TO_TRUST = 10
        private const val DEFAULT_TARGET_DB = -21.0
        private const val MIN_TARGET_DB = -26.0
        private const val MAX_TARGET_DB = -17.0
        private const val MAX_GAIN_DB = 24.0
        private const val INITIAL_GAIN_DB = 8.0
        private const val MAX_NOISE_DB = -46.0
        private const val MIN_NOISE_CAP_DB = 6.0
        private const val ADAPT_UP_DB_PER_S = 12.0
        private const val ADAPT_DOWN_DB_PER_S = 30.0
        private const val OPEN_DB_PER_S = 300.0
        private const val CLOSE_DB_PER_S = 80.0
        private const val KNEE = 24_000.0
        private const val HEADROOM = 32_767.0 - KNEE

        private fun gainOf(db: Double) = if (db == 0.0) 1.0 else 10.0.pow(db / 20.0)
        private fun dbPower(db: Double) = 10.0.pow(db / 10.0)
        private fun powerDb(p: Double) = 10.0 * log10(max(p, 1e-10))

        private fun approach(from: Double, to: Double, up: Double, down: Double): Double =
            if (to > from) min(to, from + up) else max(to, from - down)

        private fun softLimit(v: Double): Int {
            val a = abs(v)
            if (a <= KNEE) return v.toInt()
            val out = KNEE + HEADROOM * tanh((a - KNEE) / HEADROOM)
            return (if (v < 0) -out else out).toInt()
        }

        internal fun rmsDb(pcm: ByteArray, len: Int): Double {
            var sum = 0.0
            var i = 0
            while (i + 1 < len) {
                val s = ((pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)).toShort().toInt()
                sum += (s * s).toDouble()
                i += 2
            }
            val rms = sqrt(sum / max(1, len / 2))
            return if (rms < 0.5) SILENT_DB else 20.0 * log10(rms / 32_768.0)
        }
    }
}
