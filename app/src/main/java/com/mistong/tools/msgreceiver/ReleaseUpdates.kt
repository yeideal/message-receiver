/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class ReleaseAsset(
    val name: String,
    val url: String,
    val uploaded: Boolean,
    val size: Long,
)

internal data class ReleaseMetadata(
    val tag: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val notes: String,
    val assets: List<ReleaseAsset>,
    val title: String = "",
)

internal data class AppUpdate(val version: String, val code: Long, val downloadUrl: String, val releaseUrl: String, val notes: String)

internal sealed interface UpdateCheck {
    data class Available(val update: AppUpdate) : UpdateCheck
    data object Current : UpdateCheck
    data object InvalidRelease : UpdateCheck
}

internal object ReleaseUpdates {
    const val LATEST_API = "https://api.github.com/repos/yeideal/message-receiver/releases/latest"
    const val RELEASES_PAGE = "https://github.com/yeideal/message-receiver/releases"
    private const val MAX_JSON_BYTES = 512 * 1024
    private const val MAX_APK_BYTES = 250L * 1024 * 1024
    const val AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
    private val stableTag = Regex("^v(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})$")
    private val stableAsset = Regex("^message-receiver-(\\d+\\.\\d+\\.\\d+)(?:-([1-9][0-9]{0,9}))?\\.apk$")
    private val releaseTitle = Regex("^Message Receiver (\\d+\\.\\d+\\.\\d+) \\(([1-9][0-9]{0,9})\\)$")

    fun autoCheckDue(now: Long, lastAttempt: Long): Boolean =
        lastAttempt <= 0 || now < lastAttempt || now - lastAttempt >= AUTO_CHECK_INTERVAL_MS

    fun select(metadata: ReleaseMetadata, installedCode: Long): UpdateCheck {
        if (metadata.draft || metadata.prerelease || !stableTag.matches(metadata.tag)) {
            return UpdateCheck.InvalidRelease
        }
        val version = metadata.tag.removePrefix("v")
        val apks = metadata.assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.size != 1) return UpdateCheck.InvalidRelease
        val apk = apks.single()
        val match = stableAsset.matchEntire(apk.name) ?: return UpdateCheck.InvalidRelease
        if (match.groupValues[1] != version) return UpdateCheck.InvalidRelease
        // Older published files contain versionCode; newer names use the formal
        // release title produced from the APK version verified by the signing job.
        val legacyCode = match.groupValues[2].toLongOrNull()
        val titleMatch = releaseTitle.matchEntire(metadata.title)
        if (metadata.title.isNotEmpty() && titleMatch == null) return UpdateCheck.InvalidRelease
        if (titleMatch != null && titleMatch.groupValues[1] != version) return UpdateCheck.InvalidRelease
        val titleCode = titleMatch?.groupValues?.get(2)?.toLongOrNull()
        if (legacyCode != null && titleCode != null && legacyCode != titleCode) return UpdateCheck.InvalidRelease
        val code = titleCode ?: legacyCode ?: return UpdateCheck.InvalidRelease
        if (code > Int.MAX_VALUE || apk.size !in 1..MAX_APK_BYTES || !apk.uploaded) {
            return UpdateCheck.InvalidRelease
        }
        val url = "$RELEASES_PAGE/download/${metadata.tag}/${apk.name}"
        val checksums = metadata.assets.filter { it.name == "${apk.name}.sha256" }
        if (apk.url != url || checksums.size != 1) return UpdateCheck.InvalidRelease
        val checksum = checksums.single()
        if (!checksum.uploaded || checksum.size !in 1..4096 || checksum.url != "$url.sha256") {
            return UpdateCheck.InvalidRelease
        }
        return if (code <= installedCode) UpdateCheck.Current else UpdateCheck.Available(
            AppUpdate(version, code, url, "$RELEASES_PAGE/tag/${metadata.tag}", metadata.notes.take(4000))
        )
    }

    fun decode(json: String): ReleaseMetadata {
        val obj = JSONObject(json)
        val assets = obj.getJSONArray("assets")
        require(assets.length() <= 100) { "Unexpected release asset count" }
        return ReleaseMetadata(
            tag = obj.getString("tag_name"),
            draft = obj.getBoolean("draft"),
            prerelease = obj.getBoolean("prerelease"),
            notes = obj.optString("body", "").take(4000),
            title = obj.optString("name", ""),
            assets = List(assets.length()) { i ->
                val asset = assets.getJSONObject(i)
                ReleaseAsset(
                    name = asset.getString("name"),
                    url = asset.getString("browser_download_url"),
                    uploaded = asset.getString("state") == "uploaded",
                    size = asset.getLong("size"),
                )
            },
        )
    }

    // No device identifiers, settings, credentials or SMS are sent. Only the fixed public GitHub API.
    // The caller invokes this on Dispatchers.IO. Do not follow redirects from the metadata endpoint.
    @Throws(IOException::class)
    fun fetch(installedCode: Long): UpdateCheck {
        val connection = URL(LATEST_API).openConnection() as HttpsURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 6000
        connection.readTimeout = 8000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("User-Agent", "message-receiver-update-check")
        return try {
            when (connection.responseCode) {
                200 -> Unit
                403, 429 -> throw IOException("GitHub 请求受限，稍后再试")
                else -> throw IOException("GitHub 暂不可用")
            }
            if (connection.contentLengthLong > MAX_JSON_BYTES) throw IOException("GitHub 响应过大")
            val data = connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val bytes = ByteArray(8192)
                while (true) {
                    val n = input.read(bytes)
                    if (n == -1) break
                    if (out.size() + n > MAX_JSON_BYTES) throw IOException("GitHub 响应过大")
                    out.write(bytes, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
            select(decode(data), installedCode)
        } finally {
            connection.disconnect()
        }
    }
}
