/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ReceiverTheme { MessageReceiverApp() } }
    }
}

private enum class Page(val title: String) {
    STATUS("短信转发器"),
    SETTINGS("转发设置"),
    HISTORY("转发记录"),
    LICENSES("开源许可"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageReceiverApp() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val repo = remember { MessageRepository.get(context) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val pages = rememberSaveableStateHolder()
    var page by rememberSaveable { mutableStateOf(Page.STATUS) }
    var settings by remember { mutableStateOf(repo.loadSettings()) }
    var history by remember { mutableStateOf(repo.loadHistory()) }
    var testing by remember { mutableStateOf(false) }
    val smsPermission = Manifest.permission.RECEIVE_SMS
    val notificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.POST_NOTIFICATIONS
    } else null
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    val requestHistory = remember { context.getSharedPreferences("permission_requests", android.content.Context.MODE_PRIVATE) }
    fun permissionAccess(permission: String): PermissionAccess = when {
        granted(permission) -> PermissionAccess.GRANTED
        requestHistory.getBoolean(permission, false) && activity?.shouldShowRequestPermissionRationale(permission) == false ->
            PermissionAccess.SYSTEM_SETTINGS
        else -> PermissionAccess.REQUEST
    }
    fun notificationAccess(): PermissionAccess = when {
        NotificationManagerCompat.from(context).areNotificationsEnabled() -> PermissionAccess.GRANTED
        notificationPermission == null || granted(notificationPermission) -> PermissionAccess.SYSTEM_SETTINGS
        else -> permissionAccess(notificationPermission)
    }
    var smsAccess by remember { mutableStateOf(permissionAccess(smsPermission)) }
    var notifications by remember { mutableStateOf(notificationAccess()) }
    fun refreshPermissions() {
        smsAccess = permissionAccess(smsPermission)
        notifications = notificationAccess()
    }
    fun notify(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }
    fun openSystem(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure { notify("无法打开此系统设置") }
    }
    fun appSettings() = openSystem(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))

    var requestedPermission by rememberSaveable { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        requestedPermission?.let { permission ->
            requestHistory.edit().putBoolean(permission, true).apply()
        }
        requestedPermission = null
        refreshPermissions()
        if (!allowed) notify("权限尚未开启")
    }
    fun requestPermission(permission: String) {
        requestedPermission = permission
        permissionLauncher.launch(permission)
    }
    LifecycleResumeEffect(Unit) {
        refreshPermissions()
        onPauseOrDispose { }
    }
    DisposableEffect(repo) {
        val unsubscribe = repo.observeHistory { history = repo.loadHistory() }
        onDispose { unsubscribe() }
    }
    LaunchedEffect(settings.keepAliveEnabled) {
        if (settings.keepAliveEnabled) KeepAliveService.start(context) else KeepAliveService.stop(context)
    }
    fun back() { page = if (page == Page.LICENSES) Page.SETTINGS else Page.STATUS }
    BackHandler(enabled = page != Page.STATUS) { back() }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(page.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    if (page != Page.STATUS) {
                        IconButton(onClick = { back() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                actions = {
                    if (page == Page.STATUS) {
                        TextButton(onClick = { page = Page.SETTINGS }) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("设置")
                        }
                    } else if (page == Page.SETTINGS) {
                        TextButton(onClick = { page = Page.LICENSES }) { Text("开源许可") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                pages.SaveableStateProvider(page.name) {
                    when (page) {
                        Page.STATUS -> StatusScreen(
                            settings, history, smsAccess, notifications,
                            onSettings = { page = Page.SETTINGS },
                            onHistory = { page = Page.HISTORY },
                            onSmsPermission = {
                                if (smsAccess == PermissionAccess.SYSTEM_SETTINGS) appSettings() else requestPermission(smsPermission)
                            },
                            onNotificationPermission = {
                                if (notificationPermission != null && notifications == PermissionAccess.REQUEST) {
                                    requestPermission(notificationPermission)
                                } else appSettings()
                            },
                            onBatterySettings = {
                                openSystem(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            },
                        )
                        Page.SETTINGS -> SettingsScreen(settings, testing, onSave = {
                            repo.saveSettings(it)
                            settings = repo.loadSettings()
                            notify("设置已保存")
                        }, onTest = {
                            if (!testing) {
                                testing = true
                                val targets = settings.webhooks
                                scope.launch {
                                    try {
                                        val result = withContext(Dispatchers.IO) { WebhookSender.sendTest(targets) }
                                        val now = System.currentTimeMillis()
                                        repo.addHistory(SmsRecord(now, "测试号码", "Webhook 测试", now,
                                            if (result.isSuccess) DeliveryStatus.TEST else DeliveryStatus.FAILED,
                                            result.getOrDefault(0), result.exceptionOrNull()?.message))
                                        notify(result.fold(
                                            onSuccess = { "测试完成，成功送达 ${it}/${targets.size} 个地址" },
                                            onFailure = { "测试失败，详情见转发记录" },
                                        ))
                                    } finally {
                                        testing = false
                                    }
                                }
                            }
                        }, onMessage = ::notify)
                        Page.LICENSES -> LicenseScreen()
                        Page.HISTORY -> HistoryScreen(history) {
                            repo.clearHistory()
                            notify("已清空转发记录")
                        }
                    }
                }
            }
        }
    }
}
