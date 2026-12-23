/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import java.net.URI
import java.net.URL
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

data class MailNoticeConfig(
    val enabled: Boolean = false, val url: String = "", val token: String = "",
    val sender: String = "", val ordinaryBody: String = "",
) {
    // Local exact match. No raw text, sender, phone number, subscription ID or authentication code leaves via Gmail.
    fun valid(): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null &&
            uri.rawPath == "/v1/mail-notice" && uri.rawFragment == null && uri.rawQuery == null &&
            (uri.port == -1 || uri.port in 1..65535) && token.matches(Regex("[A-Za-z0-9_-]{32,128}")) &&
            sender.isNotBlank() && ordinaryBody.length in 3..512 && ordinaryBody.none(Char::isDigit) &&
            !Regex("验证码|验证口令|密码|校验码|认证码|银行|转账|付款|otp|code|pass(word|code)|bank|verification|transfer", RegexOption.IGNORE_CASE).containsMatchIn(ordinaryBody)
    }
    fun matches(from: String, text: String) = enabled && valid() && from == sender && text == ordinaryBody
    override fun toString() = "MailNoticeConfig(enabled=$enabled)"
}

internal object MailNotices {
    fun payload(sim: ReceivingSim, eventId: String): JSONObject = JSONObject()
        .put("type", "notice").put("template", "ordinary-notice").put("eventId", eventId)
        .put("slotIndex", sim.slotIndex ?: JSONObject.NULL)
    fun send(config: MailNoticeConfig, sim: ReceivingSim): Boolean {
        if (!config.enabled || !config.valid()) return false
        return runCatching {
            val id = shaHex(UUID.randomUUID().toString().toByteArray())
            val conn = URL(config.url).openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 3500; conn.readTimeout = 4000
                conn.requestMethod = "POST"; conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer " + config.token)
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                val bytes = payload(sim, id).toString().toByteArray(Charsets.UTF_8)
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
                conn.responseCode == 204
            } finally { conn.disconnect() }
        }.getOrDefault(false)
    }
}
