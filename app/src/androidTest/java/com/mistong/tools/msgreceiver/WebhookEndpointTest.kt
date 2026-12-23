/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WebhookEndpointTest {
    @Test
    fun signsTheCurrentTimestampExactlyOnceAndPreservesTheToken() {
        val base = "https://oapi.dingtalk.com/robot/send?access_token=fixture%2Btoken"
        val target = WebhookEndpoint("$base&timestamp=10&sign=expired#fragment", "SEC-test-key")
        assertEquals(
            "$base&timestamp=1700000000000&sign=5xKRdki46m1sAp7DhkVqXSaZKjcwaTHOR%2BCUfcUsMSk%3D",
            target.requestUrl(1700000000000L).toString(),
        )
    }

    @Test
    fun unsignedWebhooksKeepTheirOriginalUrl() {
        val url = "https://example.com/hook?event=sms"
        assertEquals(url, WebhookEndpoint(url).requestUrl(123).toString())
        assertFalse(WebhookEndpoint.isSignable(url))
        assertFalse(WebhookEndpoint.isSignable("https://oapi.dingtalk.com.example.com/robot/send"))
    }
}
