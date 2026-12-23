/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */
package com.mistong.tools.msgreceiver

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseMetadataTest {
    @Test fun parsesGitHubResponseWithoutNetwork() {
        val json = """{
          "tag_name":"v1.0.4","name":"Message Receiver 1.0.4 (5)","draft":false,"prerelease":false,"body":"Synthetic release",
          "assets":[
            {"name":"message-receiver-1.0.4.apk","browser_download_url":"https://github.com/yeideal/message-receiver/releases/download/v1.0.4/message-receiver-1.0.4.apk","state":"uploaded","size":15000000},
            {"name":"message-receiver-1.0.4.apk.sha256","browser_download_url":"https://github.com/yeideal/message-receiver/releases/download/v1.0.4/message-receiver-1.0.4.apk.sha256","state":"uploaded","size":100}
          ]}
        """
        val result = ReleaseUpdates.select(ReleaseUpdates.decode(json), 4) as UpdateCheck.Available
        assertEquals(5L, result.update.code)
        assertEquals("Synthetic release", result.update.notes)
        assertTrue(result.update.downloadUrl.endsWith("/message-receiver-1.0.4.apk"))
    }
}
