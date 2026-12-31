package net.cinmnya.minebbs.data

import android.content.Context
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
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/** 应用内下载更新包，多个下载地址依次尝试，支持进度回调和 SHA-256 校验。 */
object UpdateDownloader {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun updatesDir(context: Context): File =
        File(context.filesDir, "updates").apply { mkdirs() }

    suspend fun download(
        context: Context,
        urls: List<String>,
        expectedSize: Long?,
        sha256: String?,
        onProgress: suspend (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = updatesDir(context)
        val target = File(dir, "app-update.apk")
        val part = File(dir, "app-update.apk.part")
        var lastError: String? = null
        var lastReport = 0L
        for (url in urls) {
            part.delete()
            val error = try {
                downloadOne(url, part, expectedSize, sha256) { fraction ->
                    val now = System.currentTimeMillis()
                    if (fraction >= 1f || now - lastReport >= 80) {
                        lastReport = now
                        withContext(Dispatchers.Main) { onProgress(fraction) }
                    }
                }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                describe(e)
            }
            if (error == null) {
                target.delete()
                if (part.renameTo(target)) {
                    withContext(Dispatchers.Main) { onProgress(1f) }
                    return@withContext target
                }
                lastError = "保存安装包失败"
            } else {
                lastError = error
                part.delete()
            }
        }
        throw IOException(lastError ?: "下载失败，请检查网络后重试")
    }

    private suspend fun downloadOne(
        url: String,
        part: File,
        expectedSize: Long?,
        sha256: String?,
        onProgress: suspend (Float) -> Unit
    ) {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("User-Agent", "MineBBS-Community-Android")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("下载失败（HTTP ${resp.code}）")
            val body = resp.body ?: throw IOException("下载内容为空")
            val declared = body.contentLength().takeIf { it > 0 }
            val total = declared ?: expectedSize ?: -1L
            var downloaded = 0L
            var lastPercent = -1
            body.byteStream().use { input ->
                FileOutputStream(part).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress((downloaded.toFloat() / total).coerceIn(0f, 0.99f))
                            }
                        }
                    }
                    output.flush()
                }
            }
            val expect = declared ?: expectedSize
            if (expect != null && expect > 0 && downloaded != expect) {
                throw IOException("下载不完整，请重试")
            }
        }
        val expectedHash = sha256?.trim()?.takeIf { it.isNotEmpty() }
        if (expectedHash != null && !expectedHash.equals(sha256Of(part), ignoreCase = true)) {
            throw IOException("安装包校验失败，请重试")
        }
    }

    private fun describe(e: Exception): String = when (e) {
        is SocketTimeoutException -> "下载超时，请检查网络后重试"
        is UnknownHostException -> "域名解析失败，请检查网络后重试"
        is ConnectException -> "无法连接下载服务器，请检查网络后重试"
        is SSLException -> "安全连接失败，请检查网络后重试"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "下载失败，请检查网络后重试"
    }

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
