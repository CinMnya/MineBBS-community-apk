package net.cinmnya.minebbs.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class DownloadProgress(
    val fileName: String? = null,
    val downloaded: Long = 0L,
    val total: Long = -1L
)

sealed interface ResourceDownloadOutcome {
    data class Saved(
        val uri: Uri,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val locationLabel: String
    ) : ResourceDownloadOutcome

    data class OpenWeb(
        val url: String,
        val reason: String? = null
    ) : ResourceDownloadOutcome
}

/** 资源页应用内下载：支持携带 MineBBS Cookie 下载站内附件或直链文件；遇到网页/网盘自动回退到应用内网页。 */
object ResourceDownloader {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val req = chain.request()
            val b = req.newBuilder()
            if (req.header("User-Agent") == null) {
                b.header("User-Agent", MineBbs.userAgent)
            }
            if (req.header("Cookie") == null && req.url.host.endsWith("minebbs.com")) {
                MineBbs.cookie()?.takeIf { it.isNotEmpty() }?.let { b.header("Cookie", it) }
            }
            chain.proceed(b.build())
        }
        .build()

    suspend fun download(
        context: Context,
        url: String,
        referer: String,
        fallbackTitle: String?,
        onProgress: suspend (DownloadProgress) -> Unit
    ): ResourceDownloadOutcome = withContext(Dispatchers.IO) {
        val fullUrl = MineBbs.normalizeUrl(url)
        val req = Request.Builder()
            .url(fullUrl)
            .header("Accept", "*/*")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
            .header("Referer", MineBbs.normalizeUrl(referer))
            .build()

        val call = client.newCall(req)
        try {
            call.execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                if (resp.code == 468) throw ChallengeRequired(fullUrl)

                val disposition = resp.header("Content-Disposition").orEmpty()
                val rawContentType = resp.header("Content-Type").orEmpty()
                val mimeType = rawContentType.substringBefore(';').trim().lowercase()
                    .ifEmpty { "application/octet-stream" }

                val isAttachment = isDownloadableResponse(disposition, mimeType)

                if (!isAttachment) {
                    val bodyText = runCatching { resp.body.string() }.getOrDefault("")
                    if (finalUrl.contains("/login") || bodyText.contains("data-template=\"login\"")) {
                        throw LoginRequired()
                    }
                    val err = ForumParser.formError(bodyText)
                    return@withContext ResourceDownloadOutcome.OpenWeb(finalUrl, err)
                }

                if (!resp.isSuccessful) {
                    throw IOException("下载失败（HTTP ${resp.code}）")
                }

                val fileName = resolveFileName(
                    contentDisposition = disposition,
                    finalUrl = finalUrl,
                    fallbackTitle = fallbackTitle,
                    mimeType = mimeType
                )
                val resolvedMime = if (mimeType == "application/octet-stream") {
                    guessMimeFromFileName(fileName) ?: mimeType
                } else {
                    mimeType
                }
                val total = resp.body.contentLength().takeIf { it > 0 } ?: -1L
                withContext(Dispatchers.Main) {
                    onProgress(DownloadProgress(fileName = fileName, downloaded = 0L, total = total))
                }

                saveStream(
                    context = context,
                    input = resp.body.byteStream(),
                    fileName = fileName,
                    mimeType = resolvedMime,
                    total = total,
                    onProgress = onProgress
                )
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: ChallengeRequired) {
            throw e
        } catch (e: LoginRequired) {
            throw e
        } catch (e: Exception) {
            throw IOException(describe(e), e)
        }
    }

    private suspend fun saveStream(
        context: Context,
        input: InputStream,
        fileName: String,
        mimeType: String,
        total: Long,
        onProgress: suspend (DownloadProgress) -> Unit
    ): ResourceDownloadOutcome.Saved {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MineBBS")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法创建下载文件")
            try {
                val downloaded = resolver.openOutputStream(uri)?.use { out ->
                    copyWithProgress(input, out, fileName, total, onProgress)
                } ?: throw IOException("无法写入下载文件")
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                return ResourceDownloadOutcome.Saved(
                    uri = uri,
                    fileName = fileName,
                    mimeType = mimeType,
                    sizeBytes = downloaded,
                    locationLabel = "Download/MineBBS/$fileName"
                )
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads")
            val dir = File(baseDir, "MineBBS").apply { mkdirs() }
            val target = uniqueFile(dir, fileName)
            val part = File(dir, "${target.name}.part")
            try {
                val downloaded = FileOutputStream(part).use { out ->
                    copyWithProgress(input, out, target.name, total, onProgress)
                }
                if (!part.renameTo(target)) {
                    throw IOException("保存下载文件失败")
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
                return ResourceDownloadOutcome.Saved(
                    uri = uri,
                    fileName = target.name,
                    mimeType = mimeType,
                    sizeBytes = downloaded,
                    locationLabel = target.absolutePath
                )
            } catch (e: Throwable) {
                part.delete()
                throw e
            }
        }
    }

    private suspend fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        fileName: String,
        total: Long,
        onProgress: suspend (DownloadProgress) -> Unit
    ): Long {
        val buf = ByteArray(16 * 1024)
        var downloaded = 0L
        var lastReport = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            downloaded += n
            val now = System.currentTimeMillis()
            if (now - lastReport >= 80) {
                lastReport = now
                withContext(Dispatchers.Main) {
                    onProgress(DownloadProgress(fileName = fileName, downloaded = downloaded, total = total))
                }
            }
        }
        output.flush()
        withContext(Dispatchers.Main) {
            onProgress(DownloadProgress(fileName = fileName, downloaded = downloaded, total = total.coerceAtLeast(downloaded)))
        }
        return downloaded
    }

    private fun uniqueFile(dir: File, fileName: String): File {
        val candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val stem = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        for (i in 1..999) {
            val next = File(dir, "$stem ($i)$ext")
            if (!next.exists()) return next
        }
        return File(dir, "${stem}_${System.currentTimeMillis()}$ext")
    }

    internal fun isDownloadableResponse(contentDisposition: String, mimeType: String): Boolean {
        val disp = contentDisposition.lowercase()
        if (disp.contains("attachment") || disp.contains("filename")) return true
        val m = mimeType.substringBefore(';').trim().lowercase()
        if (m.isEmpty()) return false
        return !m.startsWith("text/html") && !m.startsWith("application/xhtml")
    }

    internal fun resolveFileName(
        contentDisposition: String,
        finalUrl: String,
        fallbackTitle: String?,
        mimeType: String
    ): String {
        val fromHeader = parseContentDispositionFilename(contentDisposition)
        val fromUrl = finalUrl.substringBefore('?').substringBefore('#')
            .substringAfterLast('/')
            .let { seg -> runCatching { URLDecoder.decode(seg, "UTF-8") }.getOrDefault(seg) }
            .takeIf { it.contains('.') && !it.equals("download", ignoreCase = true) }

        val raw = fromHeader ?: fromUrl ?: fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "minebbs-resource"
        var sanitized = sanitizeFileName(raw)
        if (!sanitized.contains('.')) {
            val ext = extensionForMime(mimeType)
            if (ext != null) sanitized = "$sanitized.$ext"
        }
        return sanitized
    }

    internal fun parseContentDispositionFilename(header: String): String? {
        if (header.isBlank()) return null
        val rfc5987 = Regex("""filename\*\s*=\s*(?:UTF-8|utf-8)?'[^']*'([^;\r\n]+)""").find(header)
        if (rfc5987 != null) {
            val encoded = rfc5987.groupValues[1].trim().trim('"')
            val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)
            if (decoded.isNotBlank()) return decoded
        }
        val quoted = Regex("""filename\s*=\s*"([^"\r\n]+)"""").find(header)
        if (quoted != null) {
            val v = quoted.groupValues[1].trim()
            if (v.isNotBlank()) return v
        }
        val bare = Regex("""filename\s*=\s*([^;\r\n]+)""").find(header)
        if (bare != null) {
            val v = bare.groupValues[1].trim().trim('"')
            if (v.isNotBlank()) return v
        }
        return null
    }

    internal fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
            .trim()
            .trim('.')
        return cleaned.ifEmpty { "minebbs-resource" }.take(120)
    }

    private fun extensionForMime(mimeType: String): String? {
        val m = mimeType.substringBefore(';').trim().lowercase()
        return when (m) {
            "application/java-archive" -> "jar"
            "application/zip", "application/x-zip-compressed" -> "zip"
            "application/vnd.android.package-archive" -> "apk"
            "application/x-7z-compressed" -> "7z"
            "application/vnd.rar", "application/x-rar-compressed" -> "rar"
            "application/gzip" -> "gz"
            "application/pdf" -> "pdf"
            else -> runCatching { MimeTypeMap.getSingleton().getExtensionFromMimeType(m) }.getOrNull()
        }
    }

    private fun guessMimeFromFileName(fileName: String): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return null
        return when (ext) {
            "jar" -> "application/java-archive"
            "zip", "mcpack", "mcaddon", "mcworld", "mrpack" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            else -> runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()
        }
    }

    private fun describe(e: Exception): String = when (e) {
        is SocketTimeoutException -> "下载超时，请检查网络后重试"
        is UnknownHostException -> "域名解析失败，请检查网络后重试"
        is ConnectException -> "无法连接下载服务器，请检查网络后重试"
        is SSLException -> "安全连接失败，请检查网络后重试"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "下载失败，请检查网络后重试"
    }
}
