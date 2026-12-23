/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Telephony
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class SyntheticCardTest {
    // Offline fixture only. No SMS-provider access, receiver permissions, network or user's prefs.
    private fun pdu(text: String): ByteArray {
        val user = text.toByteArray(Charsets.UTF_16BE)
        return byteArrayOf(0, 0, 4, 0x81.toByte(), 0x21, 0x43, 0, 8, 0x62, 0x21, 0x21, 0x90.toByte(), 0, 0, 0,
            user.size.toByte()) + user
    }
    @Test fun syntheticMultipartOnDifferentCardsAndUnknown() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = "synthetic-" + UUID.randomUUID()
        val fixture = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefix + name, mode)
        }
        val repo = MessageRepository(fixture)
        val receiver = SmsReceiver()
        val a = pdu("测试"); val b = pdu("通知")
        fun inject(slot: Int?, sub: Long?) {
            val event = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
                .putExtra("pdus", arrayOf(a,a,b) as java.io.Serializable).putExtra("format", "3gpp")
            if (slot != null) event.putExtra("slot", slot)
            if (sub != null) event.putExtra("subscription",sub)
            receiver.handleSms(fixture, event, repo)
        }
        try {
            repo.saveSettings(AppSettings(forwardingEnabled = false, keepAliveEnabled = false))
            inject(0, 23); inject(0, 23); inject(1, 41); inject(null, null)
            val history = repo.loadHistory()
            assertEquals(3, history.size)
            assertEquals(setOf(ReceivingSim(0,23), ReceivingSim(1,41), ReceivingSim()), history.map { it.sim }.toSet())
            assertTrue(history.all { it.body == "测试通知" && it.status == DeliveryStatus.FILTERED })
        } finally {
            listOf("message_receiver","webhook_endpoints").forEach { base.deleteSharedPreferences(prefix + it) }
        }
    }
    @Test fun syntheticSmsToLocalTlsRelay() {
        val args = InstrumentationRegistry.getArguments()
        val cert = args.getString("fixtureCert")
        org.junit.Assume.assumeTrue("Run with relay/phone_fixture.py", cert != null)
        val port = args.getString("fixturePort")!!.toInt()
        val certBytes = android.util.Base64.decode(cert, android.util.Base64.NO_WRAP)
        val ca = java.security.cert.CertificateFactory.getInstance("X.509")
            .generateCertificate(certBytes.inputStream())
        val ks = java.security.KeyStore.getInstance(java.security.KeyStore.getDefaultType())
        ks.load(null, null); ks.setCertificateEntry("ephemeral-loopback-only", ca)
        val tm = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
        tm.init(ks)
        val tls = javax.net.ssl.SSLContext.getInstance("TLS")
        tls.init(null, tm.trustManagers, null)
        val prior = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory()
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = "synthetic-relay-" + UUID.randomUUID()
        val fixture = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefix + name, mode)
        }
        val repo = MessageRepository(fixture)
        try {
            // Scoped to this isolated instrumentation process. Hostname validation remains enabled.
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(tls.socketFactory)
            val config = MailNoticeConfig(true, "https://127.0.0.1:$port/v1/mail-notice",
                "synthetic-device-token-for-local-fixture-only", "1234", "设备检查完成")
            repo.saveSettings(AppSettings(mail = config, slotRule = SlotRule.SECOND, keepAliveEnabled = false))
            fun receive(slot: Int?) {
                val event = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
                    .putExtra("pdus", arrayOf(pdu("设备检查完成")) as java.io.Serializable).putExtra("format", "3gpp")
                if (slot != null) event.putExtra("slot",slot)
                SmsReceiver().handleSms(fixture, event, repo)
            }
            receive(0); receive(null); receive(1); receive(1)
            val history = repo.loadHistory()
            assertEquals(3, history.size)
            assertEquals(2, history.count { it.status == DeliveryStatus.FILTERED })
            assertEquals(1, history.single { it.status == DeliveryStatus.SENT }.sim.slotIndex)
            assertTrue(history.none { it.body == "设备检查完成" || it.sender == "1234" })
        } finally {
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(prior)
            listOf("message_receiver","webhook_endpoints").forEach { base.deleteSharedPreferences(prefix + it) }
        }
    }

    @Test fun mailPayloadContainsNoSmsOrPhoneData() {
        val json = MailNotices.payload(ReceivingSim(1,23), "f".repeat(64))
        assertEquals(setOf("type","template","eventId","slotIndex"),json.keys().asSequence().toSet())
        assertEquals(1,json.getInt("slotIndex")); assertTrue(MailNotices.payload(ReceivingSim(),"e".repeat(64)).isNull("slotIndex"))
    }
}
