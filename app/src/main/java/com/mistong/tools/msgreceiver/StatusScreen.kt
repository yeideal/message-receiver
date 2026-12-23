/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class PermissionAccess {
    GRANTED, REQUEST, SYSTEM_SETTINGS,
}

private enum class SetupGuide { SMS, STARTUP }

@Composable
internal fun StatusScreen(
    settings: AppSettings,
    history: List<SmsRecord>,
    smsAccess: PermissionAccess,
    notificationAccess: PermissionAccess,
    onSettings: () -> Unit,
    onHistory: () -> Unit,
    onSmsPermission: () -> Unit,
    onNotificationPermission: () -> Unit,
    onBatterySettings: () -> Unit,
) {
    var activeGuide by rememberSaveable { mutableStateOf<SetupGuide?>(null) }
    val context = LocalContext.current
    val (headline, action) = when {
        !settings.forwardingEnabled -> "转发已暂停" to "调整转发设置"
        settings.webhooks.isEmpty() && !settings.mail.enabled -> "等待配置地址" to "添加接收地址"
        smsAccess != PermissionAccess.GRANTED -> "等待短信授权" to if (smsAccess == PermissionAccess.SYSTEM_SETTINGS) "去系统设置" else "授权接收短信"
        else -> "转发已就绪" to "管理接收地址"
    }
    LazyColumn(contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(color = Color(0xFF174D40), contentColor = Color.White, shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("转发状态", style = MaterialTheme.typography.labelLarge, color = Color(0xFFBDE2D1))
                    Text(headline, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium)
                    Button(
                        onClick = if (settings.forwardingEnabled && (settings.webhooks.isNotEmpty() || settings.mail.enabled) && smsAccess != PermissionAccess.GRANTED) onSmsPermission else onSettings,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDAF2E5), contentColor = Color(0xFF164837)),
                    ) { Text(action) }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.22f))
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        SummaryValue("接收地址", settings.webhooks.size + if (settings.mail.enabled) 1 else 0)
                        SummaryValue("过滤规则", settings.allowKeywords.size + settings.allowSenders.size + settings.blockSenders.size)
                    }
                }
            }
        }
        item { SectionHeading("运行条件") }
        item {
            Panel {
                PermissionRow("短信接收", smsAccess, onSmsPermission)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                ConditionRow("验证码短信", "接收说明") { activeGuide = SetupGuide.SMS }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                PermissionRow("运行通知", notificationAccess, onNotificationPermission)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                ConditionRow(if (settings.keepAliveEnabled) "前台保活已开启" else "前台保活已关闭", "电池设置", onBatterySettings)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                ConditionRow("开机自启动", "设置指引") { activeGuide = SetupGuide.STARTUP }
            }
        }
        item { SectionHeading("最近记录", "全部历史", onHistory) }
        if (history.isEmpty()) {
            item { EmptyRecords("暂无转发记录", "收到短信或测试 Webhook 后，可在这里查看结果。") }
        } else {
            recordItems(history.take(5))
        }
    }
    activeGuide?.let { guide ->
        val startup = guide == SetupGuide.STARTUP
        val brand = DeviceStartupGuide.current()
        val instructions = if (startup) {
            listOfNotNull(
                if (!settings.keepAliveEnabled) "先到应用右上角的设置开启「前台保活」，然后保存。" else null,
                brand.instructions,
                if (android.os.Build.VERSION.SDK_INT >= 35) "Android 15 及以上版本需要在重启后打开本应用一次，才能恢复前台运行通知。" else null,
            ).joinToString("\n\n")
        } else {
            "部分系统只向默认短信应用投递受保护的验证码，转发器也就不会生成记录。\n\n请用一条普通短信测试。若能在记录里看到它，说明短信接收正常。若显示发送失败，点开记录即可查看原因。"
        }
        AlertDialog(
            onDismissRequest = { activeGuide = null },
            title = { Text(if (startup) "开机自启动设置" else "验证码接收说明") },
            text = { Text(instructions, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    if (startup) brand.openSettings(context) else {
                        activeGuide = null
                        onHistory()
                    }
                }) { Text(if (startup) "打开系统设置" else "查看转发记录") }
            },
            dismissButton = { TextButton(onClick = { activeGuide = null }) { Text("关闭") } },
        )
    }
}

@Composable
private fun SummaryValue(label: String, value: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.bodySmall, color = Color(0xFFBDE2D1))
    }
}

@Composable
private fun PermissionRow(title: String, access: PermissionAccess, onRequest: () -> Unit) {
    when (access) {
        PermissionAccess.GRANTED -> ConditionRow(title, "已允许", null)
        PermissionAccess.REQUEST -> ConditionRow(title, "去授权", onRequest)
        PermissionAccess.SYSTEM_SETTINGS -> ConditionRow(title, "去系统设置", onRequest)
    }
}

@Composable
private fun ConditionRow(title: String, value: String, onClick: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (onClick == null) {
            Text(value, Modifier.padding(horizontal = 12.dp, vertical = 14.dp), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge)
        } else {
            TextButton(onClick = onClick) { Text(value) }
        }
    }
}
