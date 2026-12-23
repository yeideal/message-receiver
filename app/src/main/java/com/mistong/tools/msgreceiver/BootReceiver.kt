/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }
        // Android 15 disallows starting a dataSync service from a boot broadcast.
        if (android.os.Build.VERSION.SDK_INT >= 35) return
        val settings = MessageRepository.get(context).loadSettings()
        if (settings.keepAliveEnabled) {
            KeepAliveService.start(context)
        }
    }
}
