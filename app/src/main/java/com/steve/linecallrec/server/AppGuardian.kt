/*
 * LineCallRecorder: a fork of CallVault (GPLv3)
 *  Copyright (C) 2026-present steve19860004
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.server

import android.os.Handler
import android.os.IBinder
import android.os.SystemClock
import com.steve.linecallrec.BuildConfig
import com.steve.linecallrec.utils.AppLogger
import java.util.concurrent.TimeUnit

/**
 * Brings the app back when the phone closes it, from inside the recorder.
 *
 * China-market ROMs close apps behind the user's back ("one-tap clean-up", which is a force stop). The recorder
 * is a shell process those cleaners leave alone — seen on an iQOO 15 on 2026-12-29: the recorder had been up for
 * hours, the app was gone, and no LINE call was noticed. So the survivor watches the other one.
 *
 * Reached through the app's own provider, the way the recorder's binder is delivered at start: asking for a
 * provider starts the process even after a force stop, and the app's normal start-up does the rest. The short
 * power allowance is what lets that start-up raise its foreground service from the background.
 *
 * Not a fight with the user: turning recording off in the app ends the watch, and a phone that keeps closing the
 * app within moments is left alone for a while.
 */
internal class AppGuardian(private val handler: Handler, private val recorder: () -> IBinder) {

    private var token: IBinder? = null
    private var recipient: IBinder.DeathRecipient? = null
    private val revivals = ArrayDeque<Long>()

    /** Watches the app process that owns [newToken]; null stops watching. */
    fun watch(newToken: IBinder?) = handler.post {
        recipient?.let { old -> runCatching { token?.unlinkToDeath(old, 0) } }
        handler.removeCallbacksAndMessages(this)
        token = newToken
        recipient = null
        if (newToken == null) {
            AppLogger.i(TAG, "No longer watching the app")
            return@post
        }
        val r = IBinder.DeathRecipient { handler.post { onAppGone(newToken) } }
        val linked = runCatching { newToken.linkToDeath(r, 0) }.isSuccess
        recipient = r
        AppLogger.i(TAG, "Watching the app (alive=$linked)")
        if (!linked) onAppGone(newToken)
    }

    private fun onAppGone(dead: IBinder) {
        if (token !== dead) return // already back, or no longer watched
        val now = SystemClock.elapsedRealtime()
        while (revivals.isNotEmpty() && now - revivals.first() > WINDOW_MS) revivals.removeFirst()
        val wait = if (revivals.size >= MAX_IN_WINDOW) PAUSE_MS else FIRST_WAIT_MS
        AppLogger.w(TAG, "The app was closed; bringing it back in ${wait / 1000}s (${revivals.size} time(s) recently)")
        handler.postAtTime({ revive(dead, 1) }, this, SystemClock.uptimeMillis() + wait)
    }

    private fun revive(dead: IBinder, attempt: Int) {
        if (token !== dead) return
        if (attempt == 1) revivals.addLast(SystemClock.elapsedRealtime())
        allowBackgroundStart()
        val ok = runCatching { BinderDelivery.deliverBinderToApp(recorder(), RecorderBinderProvider.AUTHORITY) }.getOrDefault(false)
        AppLogger.i(TAG, "Bringing the app back, attempt $attempt: ${if (ok) "started" else "refused"}")
        // The app registers a new token once it is up, which ends this. Until then, keep trying, more slowly.
        if (attempt < MAX_ATTEMPTS) {
            handler.postAtTime({ revive(dead, attempt + 1) }, this, SystemClock.uptimeMillis() + RETRY_MS * attempt)
        }
    }

    private fun allowBackgroundStart() {
        runCatching {
            val p = ProcessBuilder("cmd", "deviceidle", "tempwhitelist", "-d", "30000", BuildConfig.APPLICATION_ID)
                .redirectErrorStream(true).start()
            p.inputStream.readBytes()
            if (!p.waitFor(5, TimeUnit.SECONDS)) p.destroyForcibly()
        }.onFailure { AppLogger.w(TAG, "Could not allow a background start: ${it.message}") }
    }

    private companion object {
        const val TAG = "CV:AppGuardian"
        const val FIRST_WAIT_MS = 3_000L
        const val RETRY_MS = 30_000L
        const val MAX_ATTEMPTS = 10
        const val WINDOW_MS = 120_000L
        const val MAX_IN_WINDOW = 4
        const val PAUSE_MS = 540_000L
    }
}
