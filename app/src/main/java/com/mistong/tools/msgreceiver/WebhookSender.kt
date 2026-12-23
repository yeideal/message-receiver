/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object WebhookSender {
    fun sendSms(endpoints: List<WebhookEndpoint>, sender: String, body: String, receivedAt: Long, sim: ReceivingSim = ReceivingSim()): Result<Int> {
        return send(endpoints, "sms", sender, body, receivedAt, "短信转发器 · ${sim.label}\n发件人：$sender\n$body", sim)
    }

    fun sendTest(endpoints: List<WebhookEndpoint>): Result<Int> {
        val body = "这是一条来自短信转发器的 webhook 测试"
        return send(endpoints, "test", "测试号码", body, System.currentTimeMillis(), body)
    }

    private fun send(
        endpoints: List<WebhookEndpoint>,
        type: String,
        sender: String,
        body: String,
        receivedAt: Long,
        dingtalkText: String,
        sim: ReceivingSim? = null,
    ): Result<Int> {
        if (endpoints.isEmpty()) return Result.failure(IllegalStateException("未配置 webhook 地址"))
        val payload = JSONObject()
            .put("type", type)
            .put("sender", sender)
            .put("body", body)
            .put("receivedAt", receivedAt)
        sim?.let { payload.put("slotIndex", it.slotIndex ?: JSONObject.NULL)
            .put("subscriptionId", it.subscriptionId ?: JSONObject.NULL) }
        var successCount = 0
        val failures = mutableListOf<String>()
        endpoints.forEachIndexed { index, endpoint ->
            val result = runCatching {
                val url = endpoint.requestUrl(System.currentTimeMillis())
                val isDingtalkRobot = url.host.equals("oapi.dingtalk.com", ignoreCase = true) &&
                    url.path == "/robot/send"
                val request = if (isDingtalkRobot) {
                    JSONObject()
                        .put("msgtype", "text")
                        .put("text", JSONObject().put("content", dingtalkText))
                } else {
                    payload
                }
                post(url, request.toString(), isDingtalkRobot)
            }
            if (result.isSuccess) {
                successCount += 1
            } else {
                val error = result.exceptionOrNull()
                val reason = when (error) {
                    is DeliveryException -> error.message
                    is java.net.SocketTimeoutException -> "连接超时"
                    is java.net.UnknownHostException -> "无法解析主机名"
                    is javax.net.ssl.SSLException -> "安全连接失败"
                    else -> "无法完成请求，请检查地址和网络"
                }
                failures += "Webhook ${index + 1}：${reason ?: "请求失败"}"
            }
        }
        return if (successCount > 0) {
            Result.success(successCount)
        } else {
            Result.failure(IllegalStateException(failures.joinToString("\n")))
        }
    }

    private class DeliveryException(message: String) : Exception(message)

    private fun post(url: URL, payload: String, isDingtalkRobot: Boolean) {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use { stream ->
                stream.write(payload.toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                throw DeliveryException("HTTP $code")
            }
            if (isDingtalkRobot) {
                val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val result = runCatching { JSONObject(response) }.getOrNull()
                val errorCode = result?.optInt("errcode", Int.MIN_VALUE) ?: Int.MIN_VALUE
                if (errorCode == Int.MIN_VALUE) {
                    throw DeliveryException("钉钉响应缺少有效的 errcode")
                }
                if (errorCode != 0) {
                    throw DeliveryException("钉钉返回错误码 $errorCode")
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}
