/*
 * CallVault: FOSS call recording, self-contained over embedded ADB
 *  Copyright (C) 2026-present The CallVault Authors
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.data.voip

/**
 * Whether an app call should be recorded, given the user's per-app choices.
 *
 * Some calls should not be recorded at all: a therapist on a messenger, a work call in a
 * two-party-consent country, a personal app on a shared phone. Until this, VoIP recording was one
 * global switch — on for everything or off for everything.
 *
 * Stored as the apps that ARE recorded, starting with LINE alone ([DEFAULT_RECORDED]): this app exists for
 * LINE calls, and another messenger should only be recorded once the user has asked for it. The default is
 * never empty, so an install that has not touched the list still records what it is for.
 */
object VoipAppPolicy {

    const val LINE_PACKAGE = "jp.naver.line.android"

    val DEFAULT_RECORDED: Set<String> = setOf(LINE_PACKAGE)

    /**
     * Whether a call owned by [packageName] should be recorded.
     *
     * **An unidentified app is recorded.** The two ways of being wrong are not equal: an unwanted recording can
     * be deleted in one tap, while a call that was never recorded is gone.
     */
    fun shouldRecord(packageName: String?, recorded: Set<String>): Boolean {
        if (packageName.isNullOrBlank()) return true
        return packageName in recorded
    }

    /** The recorded set with [packageName] in it or not, for a switch being flipped. */
    fun withRecording(recorded: Set<String>, packageName: String, record: Boolean): Set<String> =
        if (record) recorded + packageName else recorded - packageName
}
