/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LicenseScreen() {
    val assets = LocalContext.current.assets
    var documents by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(assets) {
        try {
            documents = withContext(Dispatchers.IO) {
                val paths = listOf("NOTICE", "THIRD_PARTY_NOTICES.txt", "LICENSE", "runtime-components.txt") +
                    assets.list("licenses/third-party").orEmpty().sorted().map { "third-party/$it" }
                paths.map { path ->
                    path to assets.open("licenses/$path").bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
            }
        } catch (ex: java.io.IOException) {
            failed = true
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("项目版权 © 2026 yeideal · Apache-2.0", style = MaterialTheme.typography.titleMedium) }
        if (failed) item { Text("许可文件读取失败。请检查安装包完整性。") }
        else if (documents == null) item { Text("正在读取许可文件…") }
        documents.orEmpty().forEach { (name, content) ->
            item { Text(name, style = MaterialTheme.typography.titleMedium) }
            content.split(Regex("""\n\s*\n""")).filter(String::isNotBlank).forEach { paragraph ->
                item {
                    SelectionContainer {
                        Text(paragraph, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
