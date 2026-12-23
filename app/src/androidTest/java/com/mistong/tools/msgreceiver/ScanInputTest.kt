/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Test

class ScanInputTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    private fun tap(selector: BySelector) {
        requireNotNull(device.wait(Until.findObject(selector), 5_000)) { "Missing control: $selector" }.click()
        device.waitForIdle()
    }

    private fun scan(selector: BySelector, value: String) {
        val data = Intent().putExtra(QrScannerActivity.EXTRA_QR_RESULT, value)
        val result = Instrumentation.ActivityResult(Activity.RESULT_OK, data)
        val monitor = instrumentation.addMonitor(QrScannerActivity::class.java.name, result, true)
        try {
            tap(selector)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun scannedInputsRespectTheChoiceAndRemainDraftsUntilSaved() {
        val repo = MessageRepository.get(instrumentation.targetContext)
        val original = repo.loadSettings()
        val empty = original.copy(webhooks = emptyList())
        val url = "https://oapi.dingtalk.com/robot/send?access_token=fixture"
        val other = "https://example.org/hook"
        val addressScan = By.text("扫码录入")
        val secretScan = By.desc("扫码录入地址 1 的密钥")
        try {
            repo.saveSettings(empty)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                tap(By.text("设置"))
                scan(addressScan, url)
                scan(secretScan, "SEC-first")
                scan(secretScan, "-part")
                tap(By.text("追加"))
                scan(secretScan, "discard")
                tap(By.text("取消"))
                scan(addressScan, other)
                tap(By.text("替换"))
                scan(addressScan, url)
                tap(By.text("取消"))
                scan(addressScan, url)
                tap(By.text("追加"))
                tap(By.desc("返回首页"))
                tap(By.text("设置"))
                scenario.recreate()
                assertEquals(empty, repo.loadSettings())
                tap(By.text("保存设置"))
                assertEquals(listOf(WebhookEndpoint(other), WebhookEndpoint(url, "SEC-first-part")), repo.loadSettings().webhooks)

                scan(By.desc("扫码录入地址 2 的密钥"), "SEC-new")
                tap(By.text("替换"))
                tap(By.text("保存设置"))
                assertEquals(WebhookEndpoint(url, "SEC-new"), repo.loadSettings().webhooks.last())
            }
        } finally {
            repo.saveSettings(original)
        }
    }
}
