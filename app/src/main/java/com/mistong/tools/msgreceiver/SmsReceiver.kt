/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlin.concurrent.thread

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val pendingResult = goAsync()
        thread(name = "sms-webhook-forwarder") {
            try {
                handleSms(context, intent)
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal fun handleSms(context: Context, intent: Intent, repo: MessageRepository = MessageRepository.get(context)) {
        @Suppress("DEPRECATION")
        val extras = intent.extras ?: return
        @Suppress("DEPRECATION")
        val encoded = extras.get("pdus") as? Array<*> ?: return
        val pdus = encoded.map { it as? ByteArray ?: return }
        if (pdus.isEmpty()) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.size != pdus.size || messages.any { it == null }) return
        val parts = uniqueParts(pdus).map { messages[it] }
        val sender = parts.first().originatingAddress.orEmpty()
        if (parts.any { it.originatingAddress.orEmpty() != sender }) return
        val body = parts.joinToString("") { it.messageBody.orEmpty() }
        @Suppress("DEPRECATION")
        val sim = ReceivingSim.decode { key -> extras.get(key) }
        val now = System.currentTimeMillis()
        val settings = repo.loadSettings()
        if (!repo.claimEvent(eventFingerprint(sim, pdus), now)) return
        val permitted = settings.forwardingEnabled && settings.slotRule.matches(sim) &&
            settings.blockSenders.none { sender.contains(it, ignoreCase = true) }
        val webhook = permitted && settings.webhooks.isNotEmpty() && repo.shouldForward(sender, body, settings)
        val mail = permitted && settings.mail.matches(sender, body)
        val hookResult = if (webhook) WebhookSender.sendSms(settings.webhooks, sender, body, now, sim) else null
        val mailed = mail && MailNotices.send(settings.mail, sim)
        val count = (hookResult?.getOrDefault(0) ?: 0) + if (mailed) 1 else 0
        val error = listOfNotNull(hookResult?.exceptionOrNull()?.message, if (mail && !mailed) "Gmail 中继未确认投递" else null)
            .joinToString("；").ifBlank { null }
        val state = when {
            error != null -> DeliveryStatus.FAILED
            count > 0 -> DeliveryStatus.SENT
            else -> DeliveryStatus.FILTERED
        }
        // Mail-only mode records the result, never the sender or the original body.
        val mailOnly = settings.mail.enabled && settings.webhooks.isEmpty()
        repo.addHistory(SmsRecord(now, if (mailOnly) "本机通知" else sender,
            if (mailOnly) (if (mail) "普通通知已匹配" else "未匹配，不保存正文") else body,
            now, state, count, error, sim))
    }

}
