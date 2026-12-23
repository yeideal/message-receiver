/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.util.Base64
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class WebhookEndpoint(val url: String, val secret: String = "") {
    fun requestUrl(timestamp: Long): URL {
        if (secret.isEmpty()) return URL(url)
        require(isSignable(url)) { "仅支持钉钉机器人的 HTTPS 地址加签" }
        val uri = URI(url)
        val query = uri.rawQuery.orEmpty().split('&').filter { field ->
            field.isNotEmpty() && URLDecoder.decode(field.substringBefore('='), "UTF-8") !in setOf("sign", "timestamp")
        }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal("$timestamp\n$secret".toByteArray(Charsets.UTF_8))
        val signature = URLEncoder.encode(Base64.encodeToString(digest, Base64.NO_WRAP), "UTF-8")
        val base = url.substringBefore('#').substringBefore('?')
        return URL(base + "?" + (query + "timestamp=$timestamp" + "sign=$signature").joinToString("&"))
    }

    companion object {
        fun isValidUrl(value: String): Boolean {
            val uri = runCatching { URI(value) }.getOrNull() ?: return false
            return (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) &&
                !uri.host.isNullOrBlank() && uri.port in -1..65535
        }

        fun isSignable(value: String): Boolean {
            val uri = runCatching { URI(value) }.getOrNull() ?: return false
            return uri.scheme.equals("https", true) && uri.host.equals("oapi.dingtalk.com", true) &&
                uri.rawPath == "/robot/send" && uri.port in listOf(-1, 443) && uri.userInfo == null
        }
    }
}
