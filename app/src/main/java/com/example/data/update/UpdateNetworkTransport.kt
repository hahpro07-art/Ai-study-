package com.example.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlin.coroutines.coroutineContext

sealed class ManifestTransportResult {
    data class Success(val rawJson: String, val httpStatusCode: Int = 200) : ManifestTransportResult()
    data class Failure(
        val category: UpdateErrorCategory,
        val message: String,
        val httpStatusCode: Int? = null
    ) : ManifestTransportResult()
}

sealed class ApkDownloadTransportResult {
    data class Success(
        val file: File,
        val totalBytesWritten: Long,
        val resumedFromBytes: Long
    ) : ApkDownloadTransportResult()

    data class Failure(
        val category: UpdateErrorCategory,
        val message: String,
        val bytesWrittenBeforeFailure: Long = 0L,
        val httpStatusCode: Int? = null
    ) : ApkDownloadTransportResult()
}

interface UpdateNetworkTransport {
    suspend fun fetchManifest(url: String): ManifestTransportResult

    suspend fun downloadApk(
        url: String,
        destinationFile: File,
        resumeFromBytes: Long = 0L,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): ApkDownloadTransportResult
}

/**
 * Production HTTP/HTTPS transport for fetching `update.json` and streaming APK files from
 * a controlled gateway endpoint or Google Drive file ID.
 *
 * Features:
 * - Handles Google Drive large-file confirmation HTML pages (`drive.usercontent.google.com/download`).
 * - Supports HTTP Range resumable downloads (`Range: bytes=<offset>-` -> HTTP 206).
 * - Validates APK ZIP magic bytes (`PK\x03\x04`) at offset 0 so an HTML error page is never mistaken for an APK.
 */
class DefaultHttpUpdateNetworkTransport(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000
) : UpdateNetworkTransport {

    override suspend fun fetchManifest(url: String): ManifestTransportResult = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.contains("drive.google.com/drive/", ignoreCase = true) &&
            cleanUrl.contains("/folders/", ignoreCase = true)
        ) {
            return@withContext ManifestTransportResult.Failure(
                category = UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
                message = "هذا رابط مجلد Google Drive وليس رابط ملف update.json. افتح المجلد، انسخ رابط مشاركة ملف update.json نفسه (مع صلاحية أي شخص لديه الرابط: عارض) والصقه هنا. / Folder links cannot be read directly; paste the share link of the update.json file itself."
            )
        }
        if (!cleanUrl.startsWith("https://", ignoreCase = true) &&
            !cleanUrl.startsWith("http://127.0.0.1") &&
            !cleanUrl.startsWith("http://localhost")
        ) {
            return@withContext ManifestTransportResult.Failure(
                category = UpdateErrorCategory.ENDPOINT_NOT_CONFIGURED,
                message = "Update manifest endpoint must be a valid HTTPS URL."
            )
        }

        val cacheBustedUrl = appendCacheBuster(cleanUrl)
        executeFetchManifest(cacheBustedUrl, allowDriveConfirmationRetry = true)
    }

    private fun appendCacheBuster(rawUrl: String): String {
        val separator = if (rawUrl.contains("?")) "&" else "?"
        return "${rawUrl}${separator}_ts=${System.currentTimeMillis()}"
    }

    private suspend fun executeFetchManifest(
        targetUrl: String,
        allowDriveConfirmationRetry: Boolean
    ): ManifestTransportResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = openConfiguredConnection(targetUrl)
            conn.setRequestProperty("Accept", "application/json, text/plain, */*")
            val code = conn.responseCode
            val finalUrl = runCatching { conn.url?.toString().orEmpty() }.getOrDefault("")
            val contentType = conn.contentType.orEmpty().lowercase()

            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val trimmedBody = body.trimStart()
                val looksLikeHtml = contentType.contains("text/html") ||
                    trimmedBody.startsWith("<!DOCTYPE", ignoreCase = true) ||
                    trimmedBody.startsWith("<html", ignoreCase = true)

                if (looksLikeHtml) {
                    if (allowDriveConfirmationRetry) {
                        val confirmedUrl = extractGoogleDriveConfirmedDownloadUrl(body, targetUrl)
                        if (!confirmedUrl.isNullOrBlank() && confirmedUrl != targetUrl) {
                            conn.disconnect()
                            conn = null
                            return executeFetchManifest(confirmedUrl, allowDriveConfirmationRetry = false)
                        }
                    }

                    val isGoogleLoginPage = finalUrl.contains("accounts.google.com", ignoreCase = true) ||
                        body.contains("accounts.google.com/ServiceLogin", ignoreCase = true) ||
                        body.contains("Sign in - Google Accounts", ignoreCase = true) ||
                        body.contains("تسجيل الدخول", ignoreCase = true)

                    val diagnosticMsg = if (isGoogleLoginPage) {
                        "ملف update.json على Google Drive خاص ويتطلب تسجيل الدخول. افتح إعدادات مشاركة الملف في Drive واجعله «أي شخص لديه الرابط ← عارض» (Anyone with the link - Viewer)، أو استخدم رابط Cloudflare Worker. / Google Drive file is private (returned sign-in page)."
                    } else {
                        "الرابط أعاد صفحة ويب HTML بدلاً من ملف update.json الخام. تأكد من لصق رابط ملف update.json نفسه (وليس رابط المجلد) ومن مشاركته كـ «أي شخص لديه الرابط». / Endpoint returned an HTML page instead of raw JSON."
                    }

                    return ManifestTransportResult.Failure(
                        category = UpdateErrorCategory.INVALID_MANIFEST,
                        message = diagnosticMsg,
                        httpStatusCode = code
                    )
                }

                ManifestTransportResult.Success(rawJson = body, httpStatusCode = code)
            } else {
                val errCategory = classifyHttpStatus(code)
                ManifestTransportResult.Failure(
                    category = errCategory,
                    message = "HTTP $code while fetching update.json",
                    httpStatusCode = code
                )
            }
        } catch (e: SocketTimeoutException) {
            ManifestTransportResult.Failure(
                category = UpdateErrorCategory.TIMEOUT,
                message = "Connection timed out while checking for updates: ${e.message ?: "timeout"}"
            )
        } catch (e: UnknownHostException) {
            ManifestTransportResult.Failure(
                category = UpdateErrorCategory.NETWORK_UNAVAILABLE,
                message = "Unable to reach update server (offline or DNS error): ${e.message ?: "unknown host"}"
            )
        } catch (e: ConnectException) {
            ManifestTransportResult.Failure(
                category = UpdateErrorCategory.NETWORK_UNAVAILABLE,
                message = "Network connection refused or unavailable: ${e.message ?: "connect error"}"
            )
        } catch (e: IOException) {
            ManifestTransportResult.Failure(
                category = UpdateErrorCategory.NETWORK_UNAVAILABLE,
                message = "Network I/O error while checking for updates: ${e.message ?: "io error"}"
            )
        } catch (e: Exception) {
            ManifestTransportResult.Failure(
                category = UpdateErrorCategory.UNKNOWN,
                message = "Unexpected error while checking for updates: ${e.message ?: "unknown"}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    override suspend fun downloadApk(
        url: String,
        destinationFile: File,
        resumeFromBytes: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): ApkDownloadTransportResult = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://", ignoreCase = true) &&
            !cleanUrl.startsWith("http://127.0.0.1") &&
            !cleanUrl.startsWith("http://localhost")
        ) {
            return@withContext ApkDownloadTransportResult.Failure(
                category = UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
                message = "APK download URL must use HTTPS."
            )
        }

        destinationFile.parentFile?.mkdirs()
        val safeResumeOffset = if (resumeFromBytes > 0L &&
            destinationFile.exists() &&
            destinationFile.length() == resumeFromBytes
        ) {
            resumeFromBytes
        } else {
            0L
        }

        return@withContext executeDownloadWithDriveConfirmSupport(
            targetUrl = cleanUrl,
            destinationFile = destinationFile,
            resumeFromBytes = safeResumeOffset,
            allowDriveConfirmationRetry = true,
            onProgress = onProgress
        )
    }

    private suspend fun executeDownloadWithDriveConfirmSupport(
        targetUrl: String,
        destinationFile: File,
        resumeFromBytes: Long,
        allowDriveConfirmationRetry: Boolean,
        cookieHeader: String? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): ApkDownloadTransportResult {
        var conn: HttpURLConnection? = null
        var currentBytesOnDisk = resumeFromBytes
        return try {
            conn = openConfiguredConnection(targetUrl)
            conn.setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
            if (!cookieHeader.isNullOrBlank()) {
                conn.setRequestProperty("Cookie", cookieHeader)
            }
            if (resumeFromBytes > 0L) {
                conn.setRequestProperty("Range", "bytes=$resumeFromBytes-")
            }

            val code = conn.responseCode
            val responseCookies = extractCookieHeader(conn)
            val mergedCookies = mergeCookieHeaders(cookieHeader, responseCookies)
            val finalUrl = runCatching { conn.url?.toString().orEmpty() }.getOrDefault("")
            if (code !in listOf(HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_PARTIAL)) {
                return ApkDownloadTransportResult.Failure(
                    category = classifyHttpStatus(code),
                    message = "HTTP $code while downloading update APK.",
                    bytesWrittenBeforeFailure = currentBytesOnDisk,
                    httpStatusCode = code
                )
            }

            val contentType = conn.contentType.orEmpty().lowercase()
            // Google Drive sometimes returns an HTML virus-scan warning page for APKs > 25MB
            if (contentType.contains("text/html") || contentType.contains("application/xhtml")) {
                val htmlBody = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()
                conn = null

                if (allowDriveConfirmationRetry) {
                    val confirmedUrl = extractGoogleDriveConfirmedDownloadUrl(htmlBody, targetUrl)
                    if (!confirmedUrl.isNullOrBlank() && confirmedUrl != targetUrl) {
                        return executeDownloadWithDriveConfirmSupport(
                            targetUrl = confirmedUrl,
                            destinationFile = destinationFile,
                            resumeFromBytes = resumeFromBytes,
                            allowDriveConfirmationRetry = false,
                            cookieHeader = mergedCookies,
                            onProgress = onProgress
                        )
                    }
                }

                val isSignIn = finalUrl.contains("accounts.google.com", ignoreCase = true) ||
                    htmlBody.contains("accounts.google.com/ServiceLogin", ignoreCase = true) ||
                    htmlBody.contains("Sign in - Google Accounts", ignoreCase = true)
                return ApkDownloadTransportResult.Failure(
                    category = UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
                    message = if (isSignIn) {
                        "ملف التحديث APK على Google Drive خاص ويتطلب تسجيل الدخول. اجعل مجلد «ScholarAI Builds» أو ملف الـ APK مشتركاً كـ «أي شخص لديه الرابط ← عارض». / APK file on Google Drive is private (returned sign-in page)."
                    } else {
                        "Server returned an HTML page instead of an APK binary. Check Google Drive file sharing permissions or file ID."
                    },
                    bytesWrittenBeforeFailure = currentBytesOnDisk,
                    httpStatusCode = code
                )
            }

            val isPartialAppend = (code == HttpURLConnection.HTTP_PARTIAL && resumeFromBytes > 0L)
            val startingOffset = if (isPartialAppend) resumeFromBytes else 0L
            currentBytesOnDisk = startingOffset

            val contentLength = conn.contentLengthLong
            val expectedTotalBytes = if (contentLength > 0L) {
                startingOffset + contentLength
            } else {
                0L
            }

            var htmlFallbackBody: String? = null
            var nonZipDiagnostic: String? = null

            conn.inputStream.use { input ->
                val headerBuf = ByteArray(4)
                var headerBytesRead = 0
                if (!isPartialAppend) {
                    while (headerBytesRead < 4) {
                        coroutineContext.ensureActive()
                        val r = input.read(headerBuf, headerBytesRead, 4 - headerBytesRead)
                        if (r < 0) break
                        if (r > 0) headerBytesRead += r
                    }
                    val isZipHeader = headerBytesRead == 4 &&
                        headerBuf[0] == 0x50.toByte() &&
                        headerBuf[1] == 0x4B.toByte() &&
                        headerBuf[2] == 0x03.toByte() &&
                        headerBuf[3] == 0x04.toByte()
                    if (!isZipHeader) {
                        val restPreview = ByteArray(64 * 1024)
                        var restRead = 0
                        while (restRead < restPreview.size) {
                            val r = input.read(restPreview, restRead, restPreview.size - restRead)
                            if (r <= 0) break
                            restRead += r
                        }
                        val combined = ByteArray(headerBytesRead + restRead)
                        System.arraycopy(headerBuf, 0, combined, 0, headerBytesRead)
                        System.arraycopy(restPreview, 0, combined, headerBytesRead, restRead)
                        val textPreview = String(combined, Charsets.UTF_8).trimStart()
                        val looksLikeHtml = textPreview.startsWith("<!DOCTYPE", ignoreCase = true) ||
                            textPreview.startsWith("<html", ignoreCase = true) ||
                            textPreview.contains("drive.usercontent.google.com/download", ignoreCase = true)
                        if (looksLikeHtml) {
                            htmlFallbackBody = textPreview
                        } else {
                            val looksLikeJson = textPreview.startsWith("{")
                            nonZipDiagnostic = if (looksLikeJson) {
                                "رابط التنزيل أعاد ملف JSON بدلاً من ملف APK (Content-Type: ${contentType.ifBlank { "unknown" }}). / Download URL returned JSON instead of an APK binary."
                            } else {
                                "Downloaded stream does not have a valid APK/ZIP header (PK\\x03\\x04) [HTTP $code, ${contentType.ifBlank { "unknown" }}]."
                            }
                        }
                    }
                }

                if (htmlFallbackBody == null && nonZipDiagnostic == null) {
                    FileOutputStream(destinationFile, isPartialAppend).use { output ->
                        if (!isPartialAppend && headerBytesRead > 0) {
                            output.write(headerBuf, 0, headerBytesRead)
                            currentBytesOnDisk += headerBytesRead
                            onProgress(currentBytesOnDisk, expectedTotalBytes)
                        }
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue

                            output.write(buffer, 0, read)
                            currentBytesOnDisk += read
                            onProgress(currentBytesOnDisk, expectedTotalBytes)
                        }
                        output.flush()
                        runCatching { output.fd.sync() }
                    }
                }
            }

            if (htmlFallbackBody != null) {
                conn.disconnect()
                conn = null
                if (allowDriveConfirmationRetry) {
                    val confirmedUrl = extractGoogleDriveConfirmedDownloadUrl(htmlFallbackBody!!, targetUrl)
                    if (!confirmedUrl.isNullOrBlank() && confirmedUrl != targetUrl) {
                        return executeDownloadWithDriveConfirmSupport(
                            targetUrl = confirmedUrl,
                            destinationFile = destinationFile,
                            resumeFromBytes = resumeFromBytes,
                            allowDriveConfirmationRetry = false,
                            cookieHeader = mergedCookies,
                            onProgress = onProgress
                        )
                    }
                }
                destinationFile.delete()
                return ApkDownloadTransportResult.Failure(
                    category = UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
                    message = "ملف الـ APK أعاد صفحة ويب HTML بدلاً من ملف التثبيت. تأكد من مشاركة ملف الـ APK أو مجلد التحديثات كـ «أي شخص لديه الرابط ← عارض». / Server returned HTML instead of an APK binary.",
                    bytesWrittenBeforeFailure = 0L,
                    httpStatusCode = code
                )
            }

            if (nonZipDiagnostic != null) {
                destinationFile.delete()
                return ApkDownloadTransportResult.Failure(
                    category = UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
                    message = nonZipDiagnostic!!,
                    bytesWrittenBeforeFailure = 0L,
                    httpStatusCode = code
                )
            }

            if (currentBytesOnDisk <= 0L) {
                destinationFile.delete()
                return ApkDownloadTransportResult.Failure(
                    category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                    message = "Downloaded APK stream was empty (0 bytes).",
                    bytesWrittenBeforeFailure = 0L
                )
            }

            if (expectedTotalBytes > 0L && currentBytesOnDisk < expectedTotalBytes) {
                return ApkDownloadTransportResult.Failure(
                    category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                    message = "Download interrupted before completion ($currentBytesOnDisk / $expectedTotalBytes bytes).",
                    bytesWrittenBeforeFailure = currentBytesOnDisk
                )
            }

            ApkDownloadTransportResult.Success(
                file = destinationFile,
                totalBytesWritten = currentBytesOnDisk,
                resumedFromBytes = startingOffset
            )
        } catch (e: SocketTimeoutException) {
            ApkDownloadTransportResult.Failure(
                category = UpdateErrorCategory.TIMEOUT,
                message = "APK download timed out after $currentBytesOnDisk bytes: ${e.message ?: "timeout"}",
                bytesWrittenBeforeFailure = currentBytesOnDisk
            )
        } catch (e: IOException) {
            ApkDownloadTransportResult.Failure(
                category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                message = "APK download interrupted after $currentBytesOnDisk bytes: ${e.message ?: "I/O error"}",
                bytesWrittenBeforeFailure = currentBytesOnDisk
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun openConfiguredConnection(urlString: String): HttpURLConnection {
        val conn = URL(urlString).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.instanceFollowRedirects = true
        conn.useCaches = false
        conn.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
        conn.setRequestProperty("Pragma", "no-cache")
        conn.setRequestProperty("User-Agent", "ScholarAI-Android-AutoUpdater/1.0")
        return conn
    }

    private fun extractCookieHeader(conn: HttpURLConnection): String? {
        val setCookies = conn.headerFields
            ?.entries
            ?.filter { (key, _) -> key != null && key.equals("Set-Cookie", ignoreCase = true) }
            ?.flatMap { it.value.orEmpty() }
            .orEmpty()
        if (setCookies.isEmpty()) return null
        val pairs = setCookies.mapNotNull { raw ->
            val pair = raw.substringBefore(";").trim()
            pair.takeIf { it.contains("=") }
        }
        return pairs.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }

    private fun mergeCookieHeaders(existing: String?, incoming: String?): String? {
        if (existing.isNullOrBlank()) return incoming
        if (incoming.isNullOrBlank()) return existing
        val map = linkedMapOf<String, String>()
        (existing.split(";") + incoming.split(";")).forEach { part ->
            val trimmed = part.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                map[trimmed.substring(0, eqIdx).trim()] = trimmed.substring(eqIdx + 1).trim()
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }.ifBlank { null }
    }

    companion object {
        fun classifyHttpStatus(statusCode: Int): UpdateErrorCategory {
            return when {
                statusCode == 404 -> UpdateErrorCategory.HTTP_NOT_FOUND
                statusCode in 500..599 -> UpdateErrorCategory.HTTP_SERVER_ERROR
                statusCode == 408 || statusCode == 504 -> UpdateErrorCategory.TIMEOUT
                else -> UpdateErrorCategory.HTTP_SERVER_ERROR
            }
        }

        /**
         * Parses Google Drive's large-file virus-scan confirmation HTML page to extract the
         * direct `drive.usercontent.google.com/download` confirmation URL.
         */
        fun extractGoogleDriveConfirmedDownloadUrl(html: String, originalUrl: String): String? {
            val actionMatch = Regex("""action=["'](https://drive\.usercontent\.google\.com/download[^"']*)["']""")
                .find(html)
                ?.groupValues
                ?.getOrNull(1)
                ?.replace("&amp;", "&")

            val idParam = Regex("""name=["']id["']\s+value=["']([^"']+)["']""").find(html)?.groupValues?.getOrNull(1)
                ?: Regex("""[?&]id=([A-Za-z0-9_\-]+)""").find(originalUrl)?.groupValues?.getOrNull(1)
            val confirmParam = Regex("""name=["']confirm["']\s+value=["']([^"']+)["']""").find(html)?.groupValues?.getOrNull(1)
                ?: "t"
            val uuidParam = Regex("""name=["']uuid["']\s+value=["']([^"']+)["']""").find(html)?.groupValues?.getOrNull(1)

            if (!idParam.isNullOrBlank() && (!actionMatch.isNullOrBlank() || !uuidParam.isNullOrBlank())) {
                val base = actionMatch?.substringBefore("?") ?: "https://drive.usercontent.google.com/download"
                val sb = StringBuilder(base)
                    .append("?id=").append(idParam)
                    .append("&export=download")
                    .append("&confirm=").append(confirmParam)
                if (!uuidParam.isNullOrBlank()) {
                    sb.append("&uuid=").append(uuidParam)
                }
                return sb.toString()
            }
            return null
        }
    }
}
