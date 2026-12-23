/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

data class AppSettings(
    val webhooks: List<WebhookEndpoint> = emptyList(),
    val allowKeywords: List<String> = emptyList(),
    val allowSenders: List<String> = emptyList(),
    val blockSenders: List<String> = emptyList(),
    val forwardingEnabled: Boolean = true,
    val keepAliveEnabled: Boolean = true,
    val slotRule: SlotRule = SlotRule.ALL,
    val mail: MailNoticeConfig = MailNoticeConfig(),
)

data class SmsRecord(
    val id: Long,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val status: DeliveryStatus,
    val targetCount: Int,
    val error: String? = null,
    val sim: ReceivingSim = ReceivingSim(),
)

enum class DeliveryStatus {
    SENT,
    FILTERED,
    FAILED,
    TEST,
}
