/*
 * LineCallRecorder: a fork of CallVault (GPLv3)
 *  Copyright (C) 2026-present steve19860004
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.ui.screens

import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateUtils
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.steve.linecallrec.R
import com.steve.linecallrec.data.AppPreferences
import com.steve.linecallrec.data.voip.CallCheck
import com.steve.linecallrec.data.voip.VoipAppPolicy
import com.steve.linecallrec.system.openAppSettings
import com.steve.linecallrec.system.openDeveloperSettings
import com.steve.linecallrec.ui.common.CvCard
import com.steve.linecallrec.utils.PhoneBrand
import kotlinx.coroutines.delay

private const val VIVO_RECORDER_PACKAGE = "com.android.bbksoundrecorder"
private const val CHECK_POLL_MS = 3_000L

/** The setup steps for the phone in hand. Folded to its title on the main screen, open during setup. */
@Composable
internal fun BrandGuideCard(startOpen: Boolean = false) {
    val context = LocalContext.current
    val brand = remember { PhoneBrand.current() }
    var isOpen by rememberSaveable { mutableStateOf(startOpen) }

    CvCard {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.uni_guide_title, stringResource(nameOf(brand))),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { isOpen = !isOpen }) {
                Text(stringResource(if (isOpen) R.string.uni_guide_hide else R.string.uni_guide_show))
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Text(
                text = stringResource(R.string.uni_guide_old_android),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (isOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                stepsOf(brand).forEachIndexed { index, step ->
                    Text(
                        text = "${index + 1}. ${stringResource(step)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { context.openDeveloperSettings() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.uni_guide_open_dev))
                }
                OutlinedButton(onClick = { context.openAppSettings() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.uni_guide_open_app_info))
                }
                if (brand == PhoneBrand.VIVO_CHINA) {
                    OutlinedButton(
                        onClick = { context.launchApp(VIVO_RECORDER_PACKAGE, R.string.uni_guide_no_recorder) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.uni_guide_open_recorder)) }
                }
            }
        }
    }
}

/**
 * "Did it record both sides?" The answer comes from the last app call, so testing is just calling someone on
 * LINE. Polled while on screen: the recorder reports a few moments after the call ends, often after the user
 * is already back here.
 */
@Composable
internal fun CallTestCard() {
    val context = LocalContext.current
    val check by produceState<CallCheck?>(initialValue = AppPreferences(context).getLastCallCheck(), context) {
        while (true) {
            value = AppPreferences(context).getLastCallCheck()
            delay(CHECK_POLL_MS)
        }
    }
    val brand = remember { PhoneBrand.current() }

    CvCard {
        Text(
            text = stringResource(R.string.uni_test_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        val last = check
        if (last == null) {
            Body(stringResource(R.string.uni_test_how))
        } else {
            val isGood = last.verdict == CallCheck.Verdict.BOTH
            Text(
                text = stringResource(verdictText(last.verdict)),
                style = MaterialTheme.typography.titleSmall,
                color = if (isGood) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(4.dp))
            Body(
                stringResource(
                    R.string.uni_test_sides,
                    stringResource(if (last.isMeHeard) R.string.uni_test_heard else R.string.uni_test_silent),
                    stringResource(if (last.isOtherHeard) R.string.uni_test_heard else R.string.uni_test_silent),
                )
            )
            if (last.isMeHeard && last.gainDb >= 1.0) {
                Body(stringResource(R.string.uni_test_boosted, Math.round(last.gainDb).toInt()))
            }
            adviceText(last.verdict, brand)?.let { Body(stringResource(it)) }
            Body(
                stringResource(
                    R.string.uni_test_when,
                    DateUtils.formatDateTime(
                        context, last.atMillis,
                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
                    ),
                    last.seconds.coerceAtLeast(0),
                )
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { context.launchApp(VoipAppPolicy.LINE_PACKAGE, R.string.uni_test_no_line) }) {
                Text(stringResource(R.string.uni_test_open_line))
            }
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun Context.launchApp(packageName: String, @StringRes missing: Int) {
    val intent = packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val opened = intent != null && runCatching { startActivity(intent) }.isSuccess
    if (!opened) Toast.makeText(this, missing, Toast.LENGTH_LONG).show()
}

private fun nameOf(brand: PhoneBrand): Int = when (brand) {
    PhoneBrand.XIAOMI -> R.string.uni_brand_xiaomi
    PhoneBrand.VIVO_CHINA, PhoneBrand.VIVO_OVERSEAS -> R.string.uni_brand_vivo
    PhoneBrand.OPPO -> R.string.uni_brand_oppo
    PhoneBrand.SAMSUNG -> R.string.uni_brand_samsung
    PhoneBrand.OTHER -> R.string.uni_brand_other
}

private fun stepsOf(brand: PhoneBrand): List<Int> = listOf(R.string.uni_step_dev_options, R.string.uni_step_debugging) +
    when (brand) {
        PhoneBrand.XIAOMI -> listOf(R.string.uni_step_xiaomi_security, R.string.uni_step_pair, R.string.uni_step_xiaomi_autostart)
        PhoneBrand.VIVO_CHINA -> listOf(R.string.uni_step_vivo_recorder, R.string.uni_step_pair, R.string.uni_step_vivo_background)
        PhoneBrand.VIVO_OVERSEAS -> listOf(R.string.uni_step_vivo_overseas, R.string.uni_step_pair, R.string.uni_step_vivo_background)
        PhoneBrand.OPPO -> listOf(R.string.uni_step_oppo_monitor, R.string.uni_step_pair, R.string.uni_step_oppo_background)
        PhoneBrand.SAMSUNG -> listOf(R.string.uni_step_pair, R.string.uni_step_samsung_background)
        PhoneBrand.OTHER -> listOf(R.string.uni_step_pair, R.string.uni_step_other_background)
    } + R.string.uni_step_reboot

private fun verdictText(v: CallCheck.Verdict): Int = when (v) {
    CallCheck.Verdict.BOTH -> R.string.uni_verdict_both
    CallCheck.Verdict.ONLY_ME -> R.string.uni_verdict_only_me
    CallCheck.Verdict.ONLY_OTHER -> R.string.uni_verdict_only_other
    CallCheck.Verdict.NOTHING -> R.string.uni_verdict_nothing
    CallCheck.Verdict.TOO_SHORT -> R.string.uni_verdict_too_short
    CallCheck.Verdict.NOT_STARTED -> R.string.uni_verdict_not_started
}

private fun adviceText(v: CallCheck.Verdict, brand: PhoneBrand): Int? = when (v) {
    CallCheck.Verdict.BOTH -> null
    CallCheck.Verdict.TOO_SHORT -> R.string.uni_test_how
    CallCheck.Verdict.NOT_STARTED -> R.string.uni_advice_not_started
    CallCheck.Verdict.ONLY_OTHER -> R.string.uni_advice_only_other
    CallCheck.Verdict.ONLY_ME, CallCheck.Verdict.NOTHING -> when (brand) {
        PhoneBrand.VIVO_CHINA -> R.string.uni_advice_vivo_china
        PhoneBrand.VIVO_OVERSEAS -> R.string.uni_advice_vivo_overseas
        else -> R.string.uni_advice_only_me
    }
}
