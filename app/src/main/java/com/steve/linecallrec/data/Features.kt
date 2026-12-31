/*
 * LineCallRecorder: a fork of CallVault (GPLv3)
 *  Copyright (C) 2026-present steve19860004
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.data

/** What this fork leaves out of CallVault. */
object Features {
    /**
     * Speech-to-text and AI summaries. Off: the engines (whisper.cpp, llama.cpp) are not built into the APK, so
     * every screen that leads to them is hidden and nothing may queue a run. The Kotlin that drove them stays,
     * unreachable, so CallVault's fixes can still be merged.
     */
    const val TRANSCRIPTION = false
}
