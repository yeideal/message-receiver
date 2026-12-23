/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mistong.tools.msgreceiver.bean.vo.HistoryRecordVo

@Composable
internal fun HistoryScreen(records: List<SmsRecord>, onClear: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf<DeliveryStatus?>(null) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val filtered = remember(records, filter) { records.filter { filter == null || it.status == filter } }
    LazyColumn(contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "全部", DeliveryStatus.SENT to "已送达", DeliveryStatus.FAILED to "失败",
                    DeliveryStatus.FILTERED to "已过滤", DeliveryStatus.TEST to "测试").forEach { (status, label) ->
                    FilterChip(selected = filter == status, onClick = { filter = status }, label = { Text(label) })
                }
            }
        }
        item {
            SectionHeading("${filtered.size} 条记录", if (records.isEmpty()) null else "清空全部") { confirming = true }
        }
        if (filtered.isEmpty()) {
            item {
                if (records.isEmpty()) EmptyRecords("暂无转发记录", "收到短信或测试 Webhook 后，可在这里查看结果。")
                else EmptyRecords("没有匹配的记录", "选择其他状态可查看对应的记录。")
            }
        } else {
            recordItems(filtered)
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("清空全部记录？") },
            text = { Text("将删除本机全部 ${records.size} 条转发记录，此操作无法撤销。") },
            confirmButton = { TextButton(onClick = { confirming = false; filter = null; onClear() }) {
                Text("清空全部", color = MaterialTheme.colorScheme.error)
            } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } },
        )
    }
}

internal fun LazyListScope.recordItems(records: List<SmsRecord>) {
    items(records) { record ->
        val item = remember(record) { HistoryRecordVo(record) }
        var showDetails by remember(record) { mutableStateOf(false) }
        Panel {
            Column(Modifier.fillMaxWidth().clickable(onClickLabel = "查看记录详情") { showDetails = true }.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.sender, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ResultLabel(item)
                }
                Text(item.content, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(item.time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (showDetails) {
            AlertDialog(onDismissRequest = { showDetails = false }, title = { Text("记录详情") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ResultLabel(item)
                        Text(item.sender, fontWeight = FontWeight.Medium)
                        Text(item.time, style = MaterialTheme.typography.bodySmall)
                        Text(item.content)
                        item.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                },
                confirmButton = { TextButton(onClick = { showDetails = false }) { Text("关闭") } },
            )
        }
    }
}

@Composable
private fun ResultLabel(item: HistoryRecordVo) {
    val colors = MaterialTheme.colorScheme
    val (background, ink) = when (item.status) {
        DeliveryStatus.FAILED -> colors.errorContainer to colors.onErrorContainer
        DeliveryStatus.FILTERED -> colors.surfaceVariant to colors.onSurfaceVariant
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }
    Surface(shape = RoundedCornerShape(6.dp), color = background, contentColor = ink) {
        Text(item.result, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun EmptyRecords(title: String, message: String) {
    Panel {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
