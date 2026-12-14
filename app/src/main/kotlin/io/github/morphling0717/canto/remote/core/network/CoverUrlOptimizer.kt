package io.github.morphling0717.canto.remote.core.network

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Applies battle-tested music CDN optimizations discovered during Honor Win real-device profiling:
 * - NetEase (`*.music.126.net`): append `?param=WxH` (`200y200` list thumbs, `500y500` hero/OKLab)
 * - QQ Music (`y.qq.com/music/photo_new/...`): route to Tencent static `y.gtimg.cn` (9x faster, eliminates 502s)
 *   and downscale oversized 500/800px thumbs to 300px for lists
 * - Bilibili (`*.hdslb.com`): append `@Ww_Hh_1c.webp`
 * - Loopback capture cover (`http://127.0.0.1:PORT/api/capture/cover/...`): rewrite to host LAN baseUrl
 */
object CoverUrlOptimizer {
    private val qqSizeRegex = Regex("T002R(500x500|800x800)", RegexOption.IGNORE_CASE)
    private val imgExtRegex = Regex("\\.(jpe?g|png|webp)$", RegexOption.IGNORE_CASE)
    private val loopbackCaptureRegex = Regex("^https?://(?:127\\.0\\.0\\.1|localhost)(?::\\d+)?(/api/capture/cover/.*)$", RegexOption.IGNORE_CASE)

    fun optimizeCdnUrl(rawUrl: String, size: Int = 500): String {
        val normalized = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl.trim()
        if (normalized.isEmpty()) return ""
        return try {
            val uri = URI(normalized)
            val host = uri.host?.lowercase() ?: return normalized
            val path = uri.rawPath ?: ""
            val query = uri.rawQuery

            // NetEase Music (`p1..p4.music.126.net`)
            if (host.endsWith(".music.126.net")) {
                val hasParam = query?.split("&")?.any { it.startsWith("param=") } == true
                if (!hasParam) {
                    val newQuery = if (query.isNullOrEmpty()) "param=${size}y${size}" else "$query&param=${size}y${size}"
                    return URI(uri.scheme, uri.userInfo, uri.host, uri.port, uri.path, newQuery, uri.fragment).toString()
                }
                return normalized
            }

            // QQ Music (`y.qq.com` -> `y.gtimg.cn` static CDN + 300px list downscale)
            if (host == "y.qq.com" || host.endsWith(".gtimg.cn")) {
                var newHost = uri.host
                var newPath = uri.path ?: ""
                var changed = false
                if (host == "y.qq.com" && path.startsWith("/music/photo_new/")) {
                    newHost = "y.gtimg.cn"
                    changed = true
                }
                if (size <= 300 && qqSizeRegex.containsMatchIn(newPath)) {
                    newPath = qqSizeRegex.replace(newPath, "T002R300x300")
                    changed = true
                }
                if (changed) {
                    return URI(uri.scheme, uri.userInfo, newHost, uri.port, newPath, uri.query, uri.fragment).toString()
                }
                return normalized
            }

            // Bilibili (`*.hdslb.com`)
            if (host.endsWith(".hdslb.com") && !path.contains("@") && imgExtRegex.containsMatchIn(path)) {
                val newPath = "${uri.path}@${size}w_${size}h_1c.webp"
                return URI(uri.scheme, uri.userInfo, uri.host, uri.port, newPath, uri.query, uri.fragment).toString()
            }

            normalized
        } catch (_: Exception) {
            normalized
        }
    }

    fun resolveForHost(rawUrl: String?, baseUrl: String, size: Int = 500): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val cleanBase = baseUrl.trimEnd('/')

        // Relative API/proxy path
        if (trimmed.startsWith("/")) {
            return "$cleanBase$trimmed"
        }

        // Loopback GSMTC/WeSing capture cover -> rewrite to LAN host
        val loopbackMatch = loopbackCaptureRegex.matchEntire(trimmed)
        if (loopbackMatch != null) {
            return "$cleanBase${loopbackMatch.groupValues[1]}"
        }

        // Already proxied on localhost -> rewrite origin
        if (trimmed.contains("/proxy/image?url=")) {
            val idx = trimmed.indexOf("/proxy/image?url=")
            return "$cleanBase${trimmed.substring(idx)}"
        }

        if (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("//")) {
            val optimized = optimizeCdnUrl(trimmed, size)
            val encoded = URLEncoder.encode(optimized, StandardCharsets.UTF_8.name())
            return "$cleanBase/proxy/image?url=$encoded"
        }
        return null
    }
}
