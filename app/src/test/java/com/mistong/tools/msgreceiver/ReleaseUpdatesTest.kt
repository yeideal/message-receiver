/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */
package com.mistong.tools.msgreceiver

import org.junit.Assert.*
import org.junit.Test

class ReleaseUpdatesTest {
    private fun release(version: String = "1.0.4", code: String = "5"): ReleaseMetadata {
        val name = "message-receiver-$version-$code.apk"
        val url = "https://github.com/yeideal/message-receiver/releases/download/v$version/$name"
        return ReleaseMetadata("v$version", false, false, "更新说明", listOf(
            ReleaseAsset(name, url, true, 15395109),
            ReleaseAsset("$name.sha256", "$url.sha256", true, 100),
        ))
    }

    @Test fun validNewerPublishedReleaseIsShown() {
        val result = ReleaseUpdates.select(release(), 4) as UpdateCheck.Available
        assertEquals("1.0.4", result.update.version)
        assertEquals(5L, result.update.code)
        assertEquals("https://github.com/yeideal/message-receiver/releases/download/v1.0.4/message-receiver-1.0.4-5.apk", result.update.downloadUrl)
        assertEquals("更新说明", result.update.notes)
    }

    @Test fun equalOrLowerCodeCannotDowngrade() {
        assertEquals(UpdateCheck.Current, ReleaseUpdates.select(release(), 5))
        assertEquals(UpdateCheck.Current, ReleaseUpdates.select(release(), 6))
    }

    @Test fun draftPrereleaseAndMalformedTagsRejected() {
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(release().copy(draft = true), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(release().copy(prerelease = true), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(release().copy(tag = "v1.0.4-beta"), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(release().copy(tag = "v1.0.34"), 4))
    }

    @Test fun foreignLinkAndMisleadingLinkRejected() {
        val r = release()
        for (link in listOf("https://evil.invalid/app.apk", "https://github.com/evil/message-receiver/releases/download/v1.0.4/message-receiver-1.0.4-5.apk", r.assets.first().url + "?redirect=1", r.assets.first().url.replace("https:", "http:"))) {
            assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = listOf(r.assets[0].copy(url = link), r.assets[1])), 4))
        }
    }

    @Test fun missingDuplicateOrPendingFilesRejected() {
        val r = release()
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = listOf(r.assets.first())), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = r.assets + r.assets.first()), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = r.assets + r.assets.last()), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = listOf(r.assets.first().copy(uploaded = false), r.assets.last())), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = listOf(r.assets.first().copy(size = 0), r.assets.last())), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = listOf(r.assets.first(), r.assets.last().copy(url = "https://evil.invalid/checksum"))), 4))
    }

    @Test fun wrongNamingAndOutOfRangeCodeRejected() {
        val r = release()
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = listOf(r.assets.first().copy(name = "debug.apk"), r.assets.last())), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(release(code = "9999999999"), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(release(code = "0"), 4))
    }

    private fun cleanRelease(version: String = "1.0.4", code: String = "5"): ReleaseMetadata {
        val name = "message-receiver-$version.apk"
        val url = "https://github.com/yeideal/message-receiver/releases/download/v$version/$name"
        return ReleaseMetadata("v$version", false, false, "更新说明", listOf(
            ReleaseAsset(name, url, true, 15395109),
            ReleaseAsset("$name.sha256", "$url.sha256", true, 100),
        ), "Message Receiver $version ($code)")
    }

    @Test fun cleanNameUsesVerifiedTitleVersionCode() {
        val result = ReleaseUpdates.select(cleanRelease(), 4) as UpdateCheck.Available
        assertEquals(5L, result.update.code)
        assertEquals("https://github.com/yeideal/message-receiver/releases/download/v1.0.4/message-receiver-1.0.4.apk", result.update.downloadUrl)
        assertEquals(UpdateCheck.Current, ReleaseUpdates.select(cleanRelease(), 5))
        assertEquals(UpdateCheck.Current, ReleaseUpdates.select(cleanRelease(), 6))
    }

    @Test fun cleanNameRejectsMissingOrConflictingMetadata() {
        val r = cleanRelease()
        for (title in listOf("", "Message Receiver 1.0.3 (5)", "Message Receiver 1.0.4 (0)", "Message Receiver 1.0.4 (9999999999)", "1.0.4")) {
            assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(title = title), 4))
        }
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(r.copy(assets = r.assets + release().assets), 4))
        val legacy = release().copy(title = "Message Receiver 1.0.4 (5)")
        assertTrue(ReleaseUpdates.select(legacy, 4) is UpdateCheck.Available)
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(legacy.copy(title = "Message Receiver 1.0.4 (6)"), 4))
        assertEquals(UpdateCheck.InvalidRelease, ReleaseUpdates.select(legacy.copy(title = "Message Receiver 1.0.5 (5)"), 4))
    }

    @Test fun automaticChecksAtMostDailyButClockRollbackRecovers() {
        val day = ReleaseUpdates.AUTO_CHECK_INTERVAL_MS
        assertTrue(ReleaseUpdates.autoCheckDue(day, 0))
        assertFalse(ReleaseUpdates.autoCheckDue(day, day - 1))
        assertFalse(ReleaseUpdates.autoCheckDue(2 * day - 1, day))
        assertTrue(ReleaseUpdates.autoCheckDue(2 * day, day))
        assertTrue(ReleaseUpdates.autoCheckDue(day - 1, day))
    }
}
