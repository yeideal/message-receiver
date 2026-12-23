/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import java.util.Locale

internal enum class DeviceStartupGuide(val instructions: String) {
    HUAWEI("在「启动管理」找到短信转发器，选择手动管理，打开「允许自启动」。也可在系统设置中搜索「启动管理」。"),
    XIAOMI("在系统设置中搜索「自启动」或「后台自启动」，打开短信转发器对应的开关。部分版本的入口在安全中心的权限管理中。"),
    OPPO("在系统设置中搜索「自启动」或「应用耗电管理」，选择短信转发器，打开「允许应用自启动」。"),
    VIVO("打开 i 管家，依次进入「应用管理」「权限管理」「自启动」，允许短信转发器自启动。也可在系统设置中搜索「自启动」。"),
    SAMSUNG("在系统设置的「电池」中打开「后台使用限制」，检查短信转发器是否在休眠列表中。如需持续后台运行，可添加到「从不自动休眠的应用」。"),
    GENERIC("在系统设置中搜索「自启动」或「启动管理」，找到短信转发器并允许自启动。若系统没有此开关，可在应用详情的电池设置中查看后台运行限制。");

    fun openSettings(context: Context) {
        val candidates = buildList {
            when (this@DeviceStartupGuide) {
                HUAWEI -> add(Intent("huawei.intent.action.HSM_STARTUPAPP_MANAGER").setPackage("com.huawei.systemmanager"))
                XIAOMI -> add(Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter"))
                else -> Unit
            }
            add(Intent(Settings.ACTION_SETTINGS))
        }
        for (candidate in candidates) {
            try {
                context.startActivity(candidate)
                return
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        Toast.makeText(context, "请从桌面打开系统设置", Toast.LENGTH_SHORT).show()
    }

    companion object {
        fun current(): DeviceStartupGuide {
            val brands = listOf(Build.BRAND, Build.MANUFACTURER).map { it.lowercase(Locale.ROOT) }
            return when {
                brands.any { it in setOf("huawei", "honor") } -> HUAWEI
                brands.any { it in setOf("xiaomi", "redmi", "poco") } -> XIAOMI
                brands.any { it in setOf("oppo", "realme", "oneplus") } -> OPPO
                brands.any { it in setOf("vivo", "iqoo") } -> VIVO
                "samsung" in brands -> SAMSUNG
                else -> GENERIC
            }
        }
    }
}
