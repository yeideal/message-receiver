/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

private fun String.entries() = lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()

@Composable
internal fun SettingsScreen(
    settings: AppSettings,
    testing: Boolean,
    onSave: (AppSettings) -> Unit,
    onTest: () -> Unit,
    onMessage: (String) -> Unit,
    versionName: String,
    checkingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    onOpenReleases: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var addresses by rememberSaveable { mutableStateOf(settings.webhooks.joinToString("\n") { it.url }) }
    var secrets by rememberSaveable { mutableStateOf(Bundle().apply {
        settings.webhooks.forEach { putString(it.url, it.secret) }
    }) }
    var keywords by rememberSaveable { mutableStateOf(settings.allowKeywords.joinToString("\n")) }
    var allowed by rememberSaveable { mutableStateOf(settings.allowSenders.joinToString("\n")) }
    var blocked by rememberSaveable { mutableStateOf(settings.blockSenders.joinToString("\n")) }
    var forwarding by rememberSaveable { mutableStateOf(settings.forwardingEnabled) }
    var keepAlive by rememberSaveable { mutableStateOf(settings.keepAliveEnabled) }
    var rulesOpen by rememberSaveable { mutableStateOf(false) }
    var slotRule by rememberSaveable { mutableStateOf(settings.slotRule) }
    var mailEnabled by rememberSaveable { mutableStateOf(settings.mail.enabled) }
    var mailUrl by rememberSaveable { mutableStateOf(settings.mail.url) }
    // Do not put the device token in a saved-instance-state Bundle or transfer backup.
    var mailToken by remember { mutableStateOf(settings.mail.token) }
    var mailSender by rememberSaveable { mutableStateOf(settings.mail.sender) }
    var mailBody by rememberSaveable { mutableStateOf(settings.mail.ordinaryBody) }
    val mail = MailNoticeConfig(mailEnabled, mailUrl.trim(), mailToken.trim(), mailSender.trim(), mailBody)
    val urls = addresses.entries()
    val invalid = addresses.lines().indexOfFirst { it.isNotBlank() && !WebhookEndpoint.isValidUrl(it.trim()) }
    val endpoints = urls.map { url ->
        WebhookEndpoint(url, if (WebhookEndpoint.isSignable(url)) secrets.getString(url).orEmpty().trim() else "")
    }
    val draft = AppSettings(endpoints, keywords.entries().sorted(), allowed.entries().sorted(), blocked.entries().sorted(), forwarding, keepAlive, slotRule, mail)
    val dirty = draft != settings
    val valid = (!mailEnabled || mail.valid()) && invalid == -1 && endpoints.none { endpoint -> endpoint.secret.any(Char::isWhitespace) }
    var secretTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingScan by rememberSaveable { mutableStateOf<String?>(null) }

    fun setSecret(url: String, value: String) {
        secrets = Bundle(secrets).apply { putString(url, value) }
    }
    fun applyScan(value: String, append: Boolean) {
        val target = secretTarget
        if (target == null) {
            if (append && value in urls) {
                onMessage("该地址已在列表中")
            } else {
                addresses = if (append) addresses.trimEnd() + "\n" + value else value
            }
        } else {
            val previous = if (append) secrets.getString(target).orEmpty() else ""
            setSecret(target, previous + value)
        }
        pendingScan = null
    }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val value = result.data?.getStringExtra(QrScannerActivity.EXTRA_QR_RESULT)?.trim().orEmpty()
        val target = secretTarget
        when {
            target == null && !WebhookEndpoint.isValidUrl(value) -> onMessage("二维码中没有有效的 Webhook 地址")
            target != null && (value.isEmpty() || value.any(Char::isWhitespace) || WebhookEndpoint.isValidUrl(value)) ->
                onMessage("请扫描钉钉机器人的加签密钥文本")
            (if (target == null) addresses else secrets.getString(target).orEmpty()).isNotBlank() -> pendingScan = value
            else -> applyScan(value, append = false)
        }
    }
    fun scan(target: String?) {
        focus.clearFocus()
        secretTarget = target
        scanner.launch(Intent(context, QrScannerActivity::class.java).putExtra(QrScannerActivity.EXTRA_SECRET, target != null))
    }

    Column {
        LazyColumn(Modifier.weight(1f), contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionHeading("接收地址", "扫码录入") { scan(null) }
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = addresses, onValueChange = { addresses = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("Webhook 地址") }, placeholder = { Text("https://example.com/webhook") },
                            supportingText = { Text(if (invalid >= 0) "第 ${invalid + 1} 行地址无效，请检查协议和主机名" else "每行一个地址，按顺序接收推送") },
                            isError = invalid >= 0, minLines = 2, maxLines = 5,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        )
                        endpoints.forEachIndexed { index, endpoint ->
                            if (WebhookEndpoint.isSignable(endpoint.url)) {
                                val secret = secrets.getString(endpoint.url).orEmpty()
                                OutlinedTextField(
                                    value = secret, onValueChange = { setSecret(endpoint.url, it) },
                                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                                    label = { Text("地址 ${index + 1} · 加签密钥") },
                                    supportingText = { Text(if (endpoint.secret.any(Char::isWhitespace)) "密钥不能包含空白字符" else "钉钉机器人启用加签时填写") },
                                    isError = endpoint.secret.any(Char::isWhitespace),
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    trailingIcon = { IconButton(onClick = { scan(endpoint.url) }) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = "扫码录入地址 ${index + 1} 的密钥")
                                    } },
                                )
                            }
                        }
                    }
                }
            }
            item {
                SectionHeading("运行选项")
                Panel {
                    SettingSwitch("短信转发", "关闭后只保留本机记录", forwarding) { forwarding = it }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingSwitch("前台保活", "在通知栏显示运行状态", keepAlive) { keepAlive = it }
                }
            }
            item {
                SectionHeading("接收卡槽")
                Panel {
                    Column(Modifier.padding(16.dp)) {
                        SlotRule.entries.forEach { rule ->
                            TextButton(onClick = { slotRule = rule }) {
                                Text((if (slotRule == rule) "✓ " else "") + rule.label)
                            }
                        }
                        Text("按实体卡槽筛选；交换卡片后跟随卡槽。仅选一张卡时，来源不明的短信不转发。")
                    }
                }
            }
            item {
                SectionHeading("Gmail 到达提醒")
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingSwitch("启用 Gmail 提醒", "只发普通通知到达提醒，不发短信正文、号码或验证码。需先配置自己的邮件中继。", mailEnabled) { mailEnabled = it }
                        if (mailEnabled) {
                            RuleField("HTTPS 中继地址", mailUrl, "https://你的域名/v1/mail-notice") { mailUrl = it }
                            OutlinedTextField(value = mailToken, onValueChange = { mailToken = it }, modifier = Modifier.fillMaxWidth(),
                                singleLine = true, label = { Text("设备令牌（不是邮箱密码）") }, visualTransformation = PasswordVisualTransformation())
                            RuleField("精确发送人", mailSender, "整条地址必须一致，不支持通配符。") { mailSender = it }
                            RuleField("普通短信固定全文", mailBody, "只匹配这条普通通知；不支持数字、验证码、密码或银行通知。") { mailBody = it }
                            if (!mail.valid()) Text("请填写有效的 HTTPS 中继、设备令牌、发送人和无敏感信息的普通通知全文。",
                                color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            item {
                val count = draft.allowKeywords.size + draft.allowSenders.size + draft.blockSenders.size
                SectionHeading("过滤规则 · $count", if (rulesOpen) "收起" else "编辑") { rulesOpen = !rulesOpen }
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("优先拦截黑名单发送人。白名单留空时允许其他短信，填写后匹配任一白名单条件即可转发。",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (rulesOpen) {
                            RuleField("黑名单发送人", blocked, "每行一个姓名、号码或号码片段") { blocked = it }
                            RuleField("白名单发送人", allowed, "每行一个姓名、号码或号码片段") { allowed = it }
                            RuleField("白名单内容", keywords, "每行一个短信关键词") { keywords = it }
                        }
                    }
                }
            }
            item {
                SectionHeading("关于应用")
                Panel {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("当前版本 $versionName", style = MaterialTheme.typography.bodyLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onCheckUpdate, enabled = !checkingUpdate) {
                                Text(if (checkingUpdate) "检查中…" else "检查更新")
                            }
                            TextButton(onClick = onOpenReleases) { Text("查看发布") }
                        }
                        Text("启动时每日检查 GitHub 正式版，不会自动安装。", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onTest, enabled = !dirty && !testing && endpoints.isNotEmpty() && valid,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                Text(if (testing) "测试中…" else "测试推送")
            }
            Button(onClick = {
                focus.clearFocus()
                secrets = Bundle().apply { endpoints.forEach { putString(it.url, it.secret) } }
                onSave(draft)
            }, enabled = dirty && valid, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("保存设置") }
        }
    }
    pendingScan?.let { scanned ->
        val isSecret = secretTarget != null
        AlertDialog(
            onDismissRequest = { pendingScan = null },
            title = { Text(if (isSecret) "如何录入密钥？" else "如何录入地址？") },
            text = { Text(if (isSecret) "当前已有密钥，选择替换整段密钥或将扫码文本拼接在末尾。"
                else "当前已有地址，选择替换整个地址列表或将新地址追加到末尾。保存设置后生效。") },
            confirmButton = { TextButton(onClick = { applyScan(scanned, append = true) }) { Text("追加") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingScan = null }) { Text("取消") }
                    TextButton(onClick = { applyScan(scanned, append = false) }) { Text("替换") }
                }
            },
        )
    }
}

@Composable
private fun RuleField(label: String, value: String, hint: String, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, supportingText = { Text(hint) },
        modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 4)
}

@Composable
private fun SettingSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
