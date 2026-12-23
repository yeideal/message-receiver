/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Color(0xFF146A55), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9F1E6), onPrimaryContainer = Color(0xFF164C3E),
    secondary = Color(0xFF4D675B), secondaryContainer = Color(0xFFD9EDE1),
    onSecondaryContainer = Color(0xFF164C3E),
    background = Color(0xFFF5F7F4), onBackground = Color(0xFF19251F),
    surface = Color.White, onSurface = Color(0xFF19251F),
    surfaceVariant = Color(0xFFEDF1EC), onSurfaceVariant = Color(0xFF526158),
    outline = Color(0xFF758279), outlineVariant = Color(0xFFDBE2DB),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF91D8BA), onPrimary = Color(0xFF0E392B),
    primaryContainer = Color(0xFF234F40), onPrimaryContainer = Color(0xFFBBEED5),
    secondary = Color(0xFFADC9B8), secondaryContainer = Color(0xFF2B4539),
    onSecondaryContainer = Color(0xFFC5E9D5),
    background = Color(0xFF101613), onBackground = Color(0xFFE2EAE3),
    surface = Color(0xFF1B231E), onSurface = Color(0xFFE2EAE3),
    surfaceVariant = Color(0xFF27322B), onSurfaceVariant = Color(0xFFB5C3B8),
    outline = Color(0xFF87968B), outlineVariant = Color(0xFF36443A),
)

@Composable
internal fun ReceiverTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}

internal val PagePadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp)

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Column(content = content) }
}

@Composable
internal fun SectionHeading(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}
