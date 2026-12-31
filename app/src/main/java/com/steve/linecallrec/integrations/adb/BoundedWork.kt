/*
 *  Copyright (C) 2026-present steve19860004 (LineCallRecorder), based on CallVault
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.integrations.adb

import java.util.concurrent.atomic.AtomicReference

/**
 * Runs work that may never return (a shell read whose connection died without an EOF) on a throwaway thread.
 *
 * The caller waits at most [run]'s `capMs`, so a lock it holds is always given back. Free of Android types so it
 * can be tested on the JVM.
 */
internal object BoundedWork {

    /**
     * @param onTimeout called on the caller's thread when the cap runs out, before the worker is interrupted; close
     *   whatever the worker is reading here.
     * @return the result, or null when the work timed out. An exception from the work is rethrown to the caller.
     */
    fun <T : Any> run(name: String, capMs: Long, onTimeout: () -> Unit = {}, work: () -> T): T? {
        val result = AtomicReference<Result<T>?>()
        val worker = Thread { result.set(runCatching(work)) }.apply { isDaemon = true; this.name = name }
        worker.start()
        worker.join(capMs)
        result.get()?.let { return it.getOrThrow() }
        // Closing a dead stream can itself block (it writes to the socket), so it gets its own thread too.
        Thread { runCatching(onTimeout) }.apply { isDaemon = true; this.name = "$name-close" }.start()
        worker.interrupt()
        return null
    }
}
