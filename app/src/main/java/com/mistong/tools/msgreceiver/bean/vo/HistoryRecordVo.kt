/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver.bean.vo

import com.mistong.tools.msgreceiver.DeliveryStatus
import com.mistong.tools.msgreceiver.SmsRecord
import java.text.DateFormat
import java.util.Date

internal data class HistoryRecordVo(
    val sender: String,
    val time: String,
    val status: DeliveryStatus,
    val result: String,
    val content: String,
    val error: String?,
) {
    constructor(record: SmsRecord) : this(
        record.sender.ifBlank { "未知发送人" } + if (record.status == DeliveryStatus.TEST) "" else " · " + record.sim.label,
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(record.receivedAt)),
        record.status,
        when (record.status) {
            DeliveryStatus.SENT -> "已送达 · ${record.targetCount} 个地址"
            DeliveryStatus.TEST -> "测试送达 · ${record.targetCount} 个地址"
            DeliveryStatus.FILTERED -> "已过滤"
            DeliveryStatus.FAILED -> "发送失败"
        },
        record.body, record.error,
    )
}
