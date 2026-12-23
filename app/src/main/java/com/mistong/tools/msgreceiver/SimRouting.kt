/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import java.nio.ByteBuffer
import java.security.MessageDigest

data class ReceivingSim(val slotIndex: Int? = null, val subscriptionId: Int? = null) {
    val label: String get() = slotIndex?.let { "SIM ${it + 1}" } ?: "卡槽未知"
    companion object {
        // SMS_RECEIVED extras vary by Android version/OEM. Never substitute the outgoing/default SIM.
        fun decode(read: (String) -> Any?): ReceivingSim {
            fun pick(keys: List<String>, range: LongRange): Int? {
                val values = keys.mapNotNull(read)
                if (values.isEmpty()) return null
                return values.map { raw ->
                    val n = when (raw) { is Int -> raw.toLong(); is Long -> raw; else -> return null }
                    if (n !in range) return null
                    n.toInt()
                }.distinct().singleOrNull()
            }
            return ReceivingSim(pick(listOf("android.telephony.extra.SLOT_INDEX", "slot"), 0L..7L),
                pick(listOf("android.telephony.extra.SUBSCRIPTION_INDEX", "subscription"), 0L..2147483646L))
        }
    }
}

enum class SlotRule(val label: String) {
    ALL("全部卡（含未知）"), FIRST("仅 SIM 1"), SECOND("仅 SIM 2");
    fun matches(sim: ReceivingSim) = when (this) {
        ALL -> true; FIRST -> sim.slotIndex == 0; SECOND -> sim.slotIndex == 1
    }
}

internal fun shaHex(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

// Identical encoded parts include the exact same PDU header, not merely the same text.
internal fun uniqueParts(pdus: List<ByteArray>) = pdus.indices.distinctBy { shaHex(pdus[it]) }
internal fun eventFingerprint(sim: ReceivingSim, pdus: List<ByteArray>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    fun add(data: ByteArray) {
        digest.update(ByteBuffer.allocate(4).putInt(data.size).array()); digest.update(data)
    }
    add("${sim.slotIndex}:${sim.subscriptionId}".toByteArray())
    uniqueParts(pdus).forEach { add(pdus[it]) }
    return digest.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}
