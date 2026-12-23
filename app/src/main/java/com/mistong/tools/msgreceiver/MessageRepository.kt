/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class MessageRepository internal constructor(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("message_receiver", Context.MODE_PRIVATE)

    private val endpointPrefs = context.applicationContext.getSharedPreferences("webhook_endpoints", Context.MODE_PRIVATE)

    @Synchronized
    fun loadSettings(): AppSettings {
        return AppSettings(
            webhooks = loadWebhooks(),
            slotRule = runCatching { SlotRule.valueOf(prefs.getString("slot_rule", "ALL") ?: "ALL") }.getOrDefault(SlotRule.ALL),
            mail = MailNoticeConfig(endpointPrefs.getBoolean("mail_enabled", false), endpointPrefs.getString("mail_url", "").orEmpty(),
                endpointPrefs.getString("mail_token", "").orEmpty(), endpointPrefs.getString("mail_sender", "").orEmpty(),
                endpointPrefs.getString("mail_body", "").orEmpty()),
            allowKeywords = prefs.getStringSet(KEY_ALLOW_KEYWORDS, emptySet()).orEmpty().toList().sorted(),
            allowSenders = prefs.getStringSet(KEY_ALLOW_SENDERS, emptySet()).orEmpty().toList().sorted(),
            blockSenders = prefs.getStringSet(KEY_BLOCK_SENDERS, emptySet()).orEmpty().toList().sorted(),
            forwardingEnabled = prefs.getBoolean(KEY_FORWARDING_ENABLED, true),
            keepAliveEnabled = prefs.getBoolean(KEY_KEEP_ALIVE_ENABLED, true),
        )
    }

    private fun loadWebhooks(): List<WebhookEndpoint> {
        val saved = endpointPrefs.getString(KEY_ENDPOINTS, null)
            ?: return prefs.getStringSet(KEY_WEBHOOKS, emptySet()).orEmpty().sorted().map { WebhookEndpoint(it) }
        val endpoints = JSONArray(saved)
        return buildList {
            for (index in 0 until endpoints.length()) {
                val item = endpoints.getJSONObject(index)
                add(WebhookEndpoint(item.getString("url"), item.optString("secret")))
            }
        }
    }

    @Synchronized
    fun saveSettings(settings: AppSettings) {
        val endpoints = JSONArray()
        settings.webhooks.forEach { endpoint ->
            endpoints.put(JSONObject().put("url", endpoint.url).put("secret", endpoint.secret))
        }
        endpointPrefs.edit().putString(KEY_ENDPOINTS, endpoints.toString())
            .putBoolean("mail_enabled", settings.mail.enabled).putString("mail_url", settings.mail.url)
            .putString("mail_token", settings.mail.token).putString("mail_sender", settings.mail.sender)
            .putString("mail_body", settings.mail.ordinaryBody).apply()
        prefs.edit()
            .putString("slot_rule", settings.slotRule.name)
            .remove(KEY_WEBHOOKS)
            .putStringSet(KEY_ALLOW_KEYWORDS, settings.allowKeywords.cleanSet())
            .putStringSet(KEY_ALLOW_SENDERS, settings.allowSenders.cleanSet())
            .putStringSet(KEY_BLOCK_SENDERS, settings.blockSenders.cleanSet())
            .putBoolean(KEY_FORWARDING_ENABLED, settings.forwardingEnabled)
            .putBoolean(KEY_KEEP_ALIVE_ENABLED, settings.keepAliveEnabled)
            .apply()
    }

    // Short bounded replay window; never persist the PDU or SMS text in the deduplication cache.
    @Synchronized
    fun claimEvent(key: String, now: Long): Boolean {
        val retained = prefs.getString("recent_event_keys", "").orEmpty().lineSequence().mapNotNull {
            val ts = it.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
            if (now - ts !in 0..600_000L) null else ts to it.substringAfter(':')
        }.toList()
        if (retained.any { it.second == key }) return false
        val recent = (listOf(now to key) + retained).take(128)
        prefs.edit().putString("recent_event_keys", recent.joinToString("\n") { "${it.first}:${it.second}" }).apply()
        return true
    }

    fun observeHistory(onChanged: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_HISTORY) onChanged()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onChanged()
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun loadHistory(): List<SmsRecord> {
        val raw = prefs.getString(KEY_HISTORY, "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(
                    SmsRecord(
                        id = item.optLong("id"),
                        sim = ReceivingSim(item.optInt("slotIndex", -1).takeIf { it in 0..7 },
                            item.optInt("subscriptionId", -1).takeIf { it in 0 until Int.MAX_VALUE }),
                        sender = item.optString("sender"),
                        body = item.optString("body"),
                        receivedAt = item.optLong("receivedAt"),
                        status = runCatching {
                            DeliveryStatus.valueOf(item.optString("status"))
                        }.getOrDefault(DeliveryStatus.FAILED),
                        targetCount = item.optInt("targetCount"),
                        error = item.optString("error").takeIf { it.isNotBlank() },
                    )
                )
            }
        }.sortedByDescending { it.receivedAt }
    }

    @Synchronized
    fun addHistory(record: SmsRecord) {
        val records = (listOf(record) + loadHistory()).take(MAX_HISTORY)
        val array = JSONArray()
        records.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("slotIndex", item.sim.slotIndex)
                    .put("subscriptionId", item.sim.subscriptionId)
                    .put("sender", item.sender)
                    .put("body", item.body)
                    .put("receivedAt", item.receivedAt)
                    .put("status", item.status.name)
                    .put("targetCount", item.targetCount)
                    .put("error", item.error.orEmpty())
            )
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    @Synchronized
    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    fun shouldForward(sender: String, body: String, settings: AppSettings): Boolean {
        if (!settings.forwardingEnabled) return false
        if (settings.blockSenders.any { sender.contains(it, ignoreCase = true) }) return false
        val hasAllowRules = settings.allowKeywords.isNotEmpty() || settings.allowSenders.isNotEmpty()
        if (!hasAllowRules) return true
        val senderAllowed = settings.allowSenders.any { sender.contains(it, ignoreCase = true) }
        val bodyAllowed = settings.allowKeywords.any { body.contains(it, ignoreCase = true) }
        return senderAllowed || bodyAllowed
    }

    companion object {
        private const val KEY_ENDPOINTS = "webhook_endpoints"
        private const val KEY_WEBHOOKS = "webhooks"
        private const val KEY_ALLOW_KEYWORDS = "allow_keywords"
        private const val KEY_ALLOW_SENDERS = "allow_senders"
        private const val KEY_BLOCK_SENDERS = "block_senders"
        private const val KEY_FORWARDING_ENABLED = "forwarding_enabled"
        private const val KEY_KEEP_ALIVE_ENABLED = "keep_alive_enabled"
        private const val KEY_HISTORY = "history"
        private const val MAX_HISTORY = 200

        @Volatile
        private var instance: MessageRepository? = null

        fun get(context: Context): MessageRepository {
            return instance ?: synchronized(this) {
                instance ?: MessageRepository(context).also { instance = it }
            }
        }
    }
}

private fun List<String>.cleanSet(): Set<String> {
    return map { it.trim() }.filter { it.isNotBlank() }.toSet()
}
