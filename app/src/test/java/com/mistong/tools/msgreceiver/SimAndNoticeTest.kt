/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import org.junit.Assert.*
import org.junit.Test

class SimAndNoticeTest {
    private fun sim(vararg values: Pair<String, Any>) = ReceivingSim.decode(mapOf(*values)::get)
    private val notice = MailNoticeConfig(true, "https://relay.example/v1/mail-notice", "a".repeat(32), "Studio", "设备检查完成")
    @Test fun standardAndLegacySimIds() {
        assertEquals(ReceivingSim(0, 17), sim("slot" to 0, "subscription" to 17L))
        assertEquals(ReceivingSim(1, 19), sim("android.telephony.extra.SLOT_INDEX" to 1, "android.telephony.extra.SUBSCRIPTION_INDEX" to 19))
    }
    @Test fun unknownNeverUsesDefault() {
        for (x in listOf(sim(), sim("phone" to 0), sim("slot" to -1), sim("slot" to "1"),
            sim("slot" to 0, "android.telephony.extra.SLOT_INDEX" to 1))) {
            assertEquals(null, x.slotIndex); assertFalse(SlotRule.FIRST.matches(x)); assertFalse(SlotRule.SECOND.matches(x))
            assertTrue(SlotRule.ALL.matches(x))
        }
    }
    @Test fun swapFollowsSlotNotSubscription() {
        assertTrue(SlotRule.SECOND.matches(ReceivingSim(1, 13))); assertTrue(SlotRule.SECOND.matches(ReceivingSim(1, 21)))
        assertFalse(SlotRule.SECOND.matches(ReceivingSim(0, 13))); assertFalse(SlotRule.FIRST.matches(ReceivingSim(1, 21)))
    }
    @Test fun identicalPdusDedupOnlyWithinSameReceivingCard() {
        val a = byteArrayOf(1,2,3); val b = byteArrayOf(2,2,3)
        assertEquals(listOf(0,2), uniqueParts(listOf(a, a.copyOf(), b)))
        assertEquals(eventFingerprint(ReceivingSim(0,17), listOf(a,b)), eventFingerprint(ReceivingSim(0,17), listOf(a,a,b)))
        assertNotEquals(eventFingerprint(ReceivingSim(0,17), listOf(a)), eventFingerprint(ReceivingSim(1,19), listOf(a)))
    }
    @Test fun mailRequiresEnabledExactSenderAndExactOrdinaryText() {
        assertTrue(notice.matches("Studio","设备检查完成"))
        assertFalse(notice.matches("Stud","设备检查完成")); assertFalse(notice.matches("Studio","设备检查完成，多余内容"))
        assertFalse(notice.copy(enabled=false).matches("Studio","设备检查完成"))
        assertFalse(notice.copy(ordinaryBody="验证码").valid()); assertFalse(notice.copy(ordinaryBody="test123456").valid())
    }
    @Test fun mailRejectsUnsafeAddressesAndSecrets() {
        for (u in listOf("http://relay.example/v1/mail-notice","https://user@relay.example/v1/mail-notice",
            "https://relay.example/v1/mail-notice?secret=a","https://relay.example/v1/mail-notice#x","https://relay.example/anything")) {
            assertFalse(notice.copy(url=u).valid())
        }
        assertFalse(notice.copy(token="short").valid())
    }
}
