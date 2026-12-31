/*
 * LineCallRecorder: a fork of CallVault (GPLv3)
 *  Copyright (C) 2026-present steve19860004
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.data.voip

/**
 * What the last app-call recording actually captured on each side: the answer the "test recording" card shows.
 *
 * Read from the line the recorder reports when a capture ends (`NearLeveler.summary`), so every app call is a
 * test and no separate recording mode is needed.
 */
data class CallCheck(
    val atMillis: Long,
    val seconds: Int,
    val isMeHeard: Boolean,
    val isOtherHeard: Boolean,
    /** Typical speech level of the user's side as captured, dB; null when never heard. */
    val meDb: Double?,
    val otherDb: Double?,
    /** How far the user's side was raised, dB. */
    val gainDb: Double,
) {
    enum class Verdict { BOTH, ONLY_ME, ONLY_OTHER, NOTHING, TOO_SHORT, NOT_STARTED }

    val verdict: Verdict
        get() = when {
            seconds < 0 -> Verdict.NOT_STARTED
            isMeHeard && isOtherHeard -> Verdict.BOTH
            seconds < MIN_SECONDS -> Verdict.TOO_SHORT
            isMeHeard -> Verdict.ONLY_ME
            isOtherHeard -> Verdict.ONLY_OTHER
            else -> Verdict.NOTHING
        }

    fun encode(): String = listOf(atMillis, seconds, isMeHeard, isOtherHeard, meDb ?: "", otherDb ?: "", gainDb).joinToString(";")

    companion object {
        /** The call was noticed but the recording could not be started. */
        fun notStarted(atMillis: Long) = CallCheck(atMillis, -1, false, false, null, null, 0.0)

        /** A shorter call cannot prove a side silent: people may simply not have spoken yet. */
        const val MIN_SECONDS = 8

        /** Speech chunks (20 ms) needed to say a side was heard: 0.3 s. */
        private const val MIN_SPEECH_CHUNKS = 15

        private val LINE = Regex(
            """farHeard=(\w+) seconds=(\d+) levels near=(\S+) far=(\S+) gain=(\S+) nearChunks=(\d+) farChunks=(\d+)"""
        )

        /** Null when the line carries no levels (a recorder from an older build). */
        fun parse(diagnostics: String, atMillis: Long): CallCheck? {
            val g = LINE.find(diagnostics)?.groupValues ?: return null
            return CallCheck(
                atMillis = atMillis,
                seconds = g[2].toIntOrNull() ?: return null,
                isMeHeard = (g[6].toIntOrNull() ?: 0) >= MIN_SPEECH_CHUNKS,
                isOtherHeard = g[1] == "true" && (g[7].toIntOrNull() ?: 0) >= MIN_SPEECH_CHUNKS,
                meDb = g[3].toDoubleOrNull(),
                otherDb = g[4].toDoubleOrNull(),
                gainDb = g[5].toDoubleOrNull() ?: 0.0,
            )
        }

        fun decode(text: String?): CallCheck? {
            val p = text?.split(";") ?: return null
            if (p.size != 7) return null
            return CallCheck(
                atMillis = p[0].toLongOrNull() ?: return null,
                seconds = p[1].toIntOrNull() ?: return null,
                isMeHeard = p[2] == "true",
                isOtherHeard = p[3] == "true",
                meDb = p[4].toDoubleOrNull(),
                otherDb = p[5].toDoubleOrNull(),
                gainDb = p[6].toDoubleOrNull() ?: 0.0,
            )
        }
    }
}
