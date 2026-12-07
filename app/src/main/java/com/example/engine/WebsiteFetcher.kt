package com.example.engine

import com.example.model.UrlCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit

class WebsiteFetcher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    suspend fun checkUrl(rawUrl: String): UrlCheckResult = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        if (url.isBlank()) {
            return@withContext UrlCheckResult(
                url = rawUrl,
                isReachable = false,
                statusCode = 0,
                title = null,
                contentType = null,
                responseTimeMs = 0,
                errorMessage = "Please enter a valid website URL."
            )
        }

        val start = System.currentTimeMillis()
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "ZenixWeb2APK/3.0 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - start
                val contentType = resp.header("Content-Type")
                val serverHeader = resp.header("Server")
                val contentLen = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val xFrame = resp.header("X-Frame-Options")?.uppercase().orEmpty()
                val frameBlocked = xFrame == "DENY" || xFrame == "SAMEORIGIN"

                var redirects = 0
                var prior = resp.priorResponse
                while (prior != null) {
                    redirects++
                    prior = prior.priorResponse
                }

                val finalUrlStr = resp.request.url.toString()
                val isHttps = finalUrlStr.startsWith("https://", ignoreCase = true)
                val bodySample = resp.body?.string()?.take(32_768) ?: ""
                val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(bodySample)
                    ?.groupValues?.getOrNull(1)
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()

                UrlCheckResult(
                    url = finalUrlStr,
                    isReachable = resp.isSuccessful,
                    statusCode = resp.code,
                    title = title?.takeIf { it.isNotBlank() },
                    contentType = contentType,
                    responseTimeMs = elapsed,
                    errorMessage = if (!resp.isSuccessful) "HTTP ${resp.code} ${resp.message}" else null,
                    finalUrl = finalUrlStr,
                    redirectCount = redirects,
                    isHttps = isHttps,
                    serverHeader = serverHeader,
                    contentLengthBytes = if (contentLen >= 0) contentLen else bodySample.length.toLong(),
                    frameBlocked = frameBlocked
                )
            }
        }.getOrElse { ex ->
            UrlCheckResult(
                url = url,
                isReachable = false,
                statusCode = 0,
                title = null,
                contentType = null,
                responseTimeMs = System.currentTimeMillis() - start,
                errorMessage = ex.localizedMessage ?: "Connection failed",
                isHttps = url.startsWith("https://", ignoreCase = true)
            )
        }
    }

    /**
     * Parses stylesheet/script/image references regardless of HTML attribute order.
     */
    internal fun extractStylesheetHrefs(html: String): List<String> {
        val linkTagRegex = Regex("""<link\b([^>]+)>""", RegexOption.IGNORE_CASE)
        val relRegex = Regex("""\brel\s*=\s*["']?([^"'\s>]+)["']?""", RegexOption.IGNORE_CASE)
        val hrefRegex = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val out = mutableListOf<String>()
        for (tag in linkTagRegex.findAll(html)) {
            val attrs = tag.groupValues[1]
            val rel = relRegex.find(attrs)?.groupValues?.getOrNull(1).orEmpty()
            if (rel.equals("stylesheet", ignoreCase = true)) {
                val href = hrefRegex.find(attrs)?.groupValues?.getOrNull(1)
                if (!href.isNullOrBlank()) out.add(href)
            }
        }
        return out.distinct().take(12)
    }

    /**
     * Fetches the HTML page and downloads referenced CSS, CSS url() assets, JS, and images locally for Offline Snapshot mode.
     */
    suspend fun captureOfflineSnapshot(rawUrl: String, wwwDir: File): Result<Int> = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        wwwDir.mkdirs()
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "ZenixWeb2APK/3.0 (Android Offline Snapshot)")
                .build()

            var downloadedFiles = 0
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code} while fetching $url")
                }
                var html = resp.body?.string() ?: error("Empty response body")
                val baseUri = URI(resp.request.url.toString())

                File(wwwDir, "snapshot_assets").apply { mkdirs() }

                val cssHrefs = extractStylesheetHrefs(html)
                val cssUrlRegex = Regex("""url\(\s*["']?([^"')]+)["']?\s*\)""", RegexOption.IGNORE_CASE)
                var cssAssetCounter = 0

                for ((idx, href) in cssHrefs.withIndex()) {
                    val resolvedCssUrl = runCatching { baseUri.resolve(href).toString() }.getOrNull() ?: continue
                    var cssContent = fetchTextAsset(resolvedCssUrl) ?: continue
                    val cssBaseUri = runCatching { URI(resolvedCssUrl) }.getOrDefault(baseUri)

                    for (uMatch in cssUrlRegex.findAll(cssContent).take(12).toList()) {
                        val rawAssetRef = uMatch.groupValues[1].trim()
                        if (rawAssetRef.isEmpty() || rawAssetRef.startsWith("data:", true) || rawAssetRef.startsWith("#")) continue
                        val resolvedAsset = runCatching { cssBaseUri.resolve(rawAssetRef).toString() }.getOrNull() ?: continue
                        val bytes = fetchBinaryAsset(resolvedAsset) ?: continue
                        val ext = resolvedAsset.substringBefore('?').substringBefore('#')
                            .substringAfterLast('.', "bin").lowercase()
                            .takeIf { it.length in 2..5 } ?: "bin"
                        val assetName = "css_asset_${cssAssetCounter++}.$ext"
                        File(wwwDir, "snapshot_assets/$assetName").writeBytes(bytes)
                        cssContent = cssContent.replace(rawAssetRef, assetName)
                        downloadedFiles++
                    }

                    val localName = "snapshot_assets/style_$idx.css"
                    File(wwwDir, localName).writeText(cssContent)
                    html = html.replace(href, localName)
                    downloadedFiles++
                }

                val jsMatches = Regex("""<script\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .findAll(html).map { it.groupValues[1] }.distinct().take(10).toList()
                for ((idx, src) in jsMatches.withIndex()) {
                    val resolved = runCatching { baseUri.resolve(src).toString() }.getOrNull() ?: continue
                    val jsContent = fetchTextAsset(resolved) ?: continue
                    val localName = "snapshot_assets/script_$idx.js"
                    File(wwwDir, localName).writeText(jsContent)
                    html = html.replace(src, localName)
                    downloadedFiles++
                }

                val imgMatches = Regex("""<img\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .findAll(html)
                    .map { it.groupValues[1] }
                    .filter { !it.startsWith("data:", ignoreCase = true) }
                    .distinct()
                    .take(14)
                    .toList()
                for ((idx, src) in imgMatches.withIndex()) {
                    val resolved = runCatching { baseUri.resolve(src).toString() }.getOrNull() ?: continue
                    val imgBytes = fetchBinaryAsset(resolved) ?: continue
                    val ext = resolved.substringBefore('?').substringBefore('#').substringAfterLast('.', "png")
                        .lowercase()
                        .takeIf { it in setOf("png", "jpg", "jpeg", "webp", "gif", "svg", "ico") } ?: "png"
                    val localName = "snapshot_assets/img_$idx.$ext"
                    File(wwwDir, localName).writeBytes(imgBytes)
                    html = html.replace(src, localName)
                    downloadedFiles++
                }

                if (!html.contains("<base ", ignoreCase = true)) {
                    html = html.replaceFirst(
                        Regex("<head([^>]*)>", RegexOption.IGNORE_CASE),
                        "<head$1>\n<base href=\"${resp.request.url}\">"
                    )
                }

                File(wwwDir, "index.html").writeText(html)
                downloadedFiles + 1
            }
        }
    }

    private fun fetchTextAsset(url: String): String? {
        return runCatching {
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string()?.take(256_000) else null
            }
        }.getOrNull()
    }

    private fun fetchBinaryAsset(url: String): ByteArray? {
        return runCatching {
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val bytes = resp.body?.bytes()
                    if (bytes != null && bytes.size <= 1_500_000) bytes else null
                } else null
            }
        }.getOrNull()
    }
}
