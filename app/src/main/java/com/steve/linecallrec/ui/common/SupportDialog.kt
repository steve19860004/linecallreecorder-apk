/*
 * CallVault: FOSS call recording, self-contained over embedded ADB
 *  Copyright (C) 2026-present The CallVault Authors
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.steve.linecallrec.R
import com.steve.linecallrec.system.openKofi
import com.steve.linecallrec.system.openAppIssues
import com.steve.linecallrec.system.openAppSupport

/**
 * Where to donate, asked once rather than assumed.
 *
 * Support used to open Ko-fi the moment it was tapped. The links are not interchangeable: Ko-fi's
 * card processing is unavailable or awkward in some countries, many people already hold a PayPal
 * balance. Both open in the browser — no payment SDK is in the app, and nothing about the user leaves the device.
 *
 * One Donate button opens a short menu, so a fourth option never needs a wider row.
 *
 * **One dialog, wherever it is opened from.** An earlier version showed a shorter, businesslike
 * variant when the user tapped Support and the fuller note only after a release, on the reasoning
 * that someone who went looking needs a destination rather than a pitch. Two dialogs saying the same
 * thing in two voices is worse than one: whichever route you arrive by, the reason for asking is the
 * same, and the person tapping Support deliberately is the one most likely to want to read it.
 */
@Composable
fun SupportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("支持開發 ☕") },
        text = {
            Text(
                "LINE 通話錄音永久免費、不鎖功能，大部分改進來自網友回報。覺得好用的話，歡迎請開發者喝杯咖啡，讓工具繼續更新。\n\n" +
                    "遇到問題也歡迎回報（附上手機型號與 Android 版本）。\n\n" +
                    "本 App 以 CallVault（GPLv3）為基礎改作，也可以支持原作者。"
            )
        },
        confirmButton = {
            Box {
                TextButton(onClick = { menuOpen = true }) { Text("支持／回報") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("☕ 支持本 App（台灣轉帳等）") },
                        onClick = { menuOpen = false; onDismiss(); context.openAppSupport() },
                    )
                    DropdownMenuItem(
                        text = { Text("🐞 回報 bug／提建議") },
                        onClick = { menuOpen = false; onDismiss(); context.openAppIssues() },
                    )
                    DropdownMenuItem(
                        text = { Text("支持原作者 CallVault（Ko-fi）") },
                        onClick = { menuOpen = false; onDismiss(); context.openKofi() },
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("下次再說") }
        },
    )
}
