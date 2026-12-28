/*
 * LineCallRecorder: a fork of CallVault (GPLv3)
 *  Copyright (C) 2026-present steve19860004
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package com.steve.linecallrec.utils

import android.os.Build

/** The phone families whose setup differs, for the guide and the advice after a one-sided recording. */
enum class PhoneBrand {
    XIAOMI, VIVO_CHINA, VIVO_OVERSEAS, OPPO, SAMSUNG, OTHER;

    companion object {
        fun current(): PhoneBrand = of(Build.MANUFACTURER, DeviceInfo.isVivoWithoutInAppRecording())

        /** @param isVivoOverseas the vivo firmware definitely has no "In-app call recording" option. */
        fun of(manufacturer: String, isVivoOverseas: Boolean): PhoneBrand = when (manufacturer.trim().lowercase()) {
            "xiaomi", "redmi", "poco" -> XIAOMI
            "vivo", "iqoo" -> if (isVivoOverseas) VIVO_OVERSEAS else VIVO_CHINA
            "oppo", "oneplus", "realme" -> OPPO
            "samsung" -> SAMSUNG
            else -> OTHER
        }
    }
}
