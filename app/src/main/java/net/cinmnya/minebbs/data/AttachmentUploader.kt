package net.cinmnya.minebbs.data

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 上传发帖/回帖/私信附件的图片和文件。
 * 站点用的是 XenForo 的 /attachments/upload 接口，一次把整个文件按 Flow.js 单分片字段提交；
 * 上传时带上的 hash 就在上传地址里，发送内容时表单里的 attachment_hash 会把它们关联起来。
 */
object AttachmentUploader {
    private val uploadClient: OkHttpClient by lazy {
        MineBbs.client.newBuilder()
            .callTimeout(10, TimeUnit.MINUTES)
            .writeTimeout(5, TimeUnit.MINUTES)
            .readTimeout(2, TimeUnit.MINUTES)
            .build()
    }

    suspend fun upload(
        context: Context,
        slot: AttachmentSlot,
        uri: Uri,
        fileName: String,
        size: Long,
        referer: String
    ): UploadedAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = fileName.trim().ifBlank { "file" }
        val total = if (size >= 0) size else countBytes(context, uri)
        val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: guessMime(name)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("_xfToken", slot.token)
            .addFormDataPart("_xfResponseType", "json")
            .addFormDataPart("_xfWithData", "1")
            .addFormDataPart("flowChunkNumber", "1")
            .addFormDataPart("flowChunkSize", "4294967296")
            .addFormDataPart("flowCurrentChunkSize", total.toString())
            .addFormDataPart("flowTotalSize", total.toString())
            .addFormDataPart("flowIdentifier", flowIdentifier(total, name))
            .addFormDataPart("flowFilename", name)
            .addFormDataPart("flowRelativePath", name)
            .addFormDataPart("flowTotalChunks", "1")
            .addFormDataPart("upload", name, UriRequestBody(context, uri, mime, total))
            .build()
        val req = Request.Builder()
            .url(slot.uploadUrl)
            .header("User-Agent", MineBbs.userAgent)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", referer.ifBlank { MineBbs.BASE + "/" })
            .header("Origin", MineBbs.BASE)
            .post(body)
            .build()
        uploadClient.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 468) throw ChallengeRequired(slot.uploadUrl)
            if (resp.code == 401 || resp.code == 403 ||
                text.contains("data-template=\"login\"") || text.contains("/login/login")
            ) {
                throw IOException("登录已失效，请重新登录后再上传")
            }
            val trimmed = text.trim()
            if (trimmed.startsWith("{")) {
                val parsed = parseUploadResponse(trimmed, name)
                return@use parsed.copy(link = resolveLink(parsed.link))
            }
            if (resp.code >= 400) {
                val msg = runCatching { ForumParser.formError(text) }.getOrNull()
                throw IOException(msg ?: "上传失败（HTTP ${resp.code}）")
            }
            throw IOException("上传失败：站点返回了无法识别的内容，可以改用网页上传")
        }
    }

    private fun resolveLink(link: String?): String? {
        val raw = link?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return if (raw.startsWith("/")) MineBbs.BASE + raw else raw
    }

    internal fun flowIdentifier(size: Long, name: String): String {
        val cleaned = name.filter { it.isLetterOrDigit() }.ifEmpty { "file" }
        return "$size-$cleaned"
    }

    /** 解析上传接口返回的 JSON。兼容 {success,data}、{errors:[...]} 以及分片数组几种常见形态。 */
    internal fun parseUploadResponse(body: String, fallbackName: String = ""): UploadedAttachment {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) throw IOException("上传失败，站点没有返回结果")
        val obj = try {
            JSONObject(trimmed)
        } catch (e: Exception) {
            throw IOException("上传失败：站点返回了无法识别的内容，可以改用网页上传")
        }
        errorFromJson(obj)?.let { throw IOException(it) }
        val data = when (val d = obj.opt("data")) {
            is JSONObject -> d
            is JSONArray -> d.optJSONObject(0) ?: JSONObject()
            else -> obj
        }
        val att = data.optJSONObject("attachment") ?: data
        val id = att.optText("attachment_id").ifBlank { att.optText("id") }
        val name = att.optText("filename").ifBlank { fallbackName }
        val link = att.optText("link").ifBlank { att.optText("url") }.takeIf { it.isNotBlank() }
        val thumb = att.optText("thumbnail_url").takeIf { it.isNotBlank() }
        return UploadedAttachment(id = id, name = name, link = link, thumbUrl = thumb)
    }

    private fun JSONObject.optText(name: String): String =
        if (isNull(name)) "" else optString(name).let { if (it == "null") "" else it }

    private fun errorFromJson(obj: JSONObject): String? {
        val errors = obj.optJSONArray("errors")
        if (errors != null && errors.length() > 0) {
            val msg = errors.optJSONObject(0)?.optText("message").orEmpty()
            if (msg.isNotBlank()) return msg
        }
        if (!obj.optBoolean("success", true)) {
            val msg = obj.optText("error").ifBlank { obj.optText("message") }
            if (msg.isNotBlank()) return msg
            return "上传失败，文件可能不符合要求"
        }
        return null
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun countBytes(context: Context, uri: Uri): Long {
        var total = 0L
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("无法读取所选文件")
        input.use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                total += n
            }
        }
        return total
    }

    private class UriRequestBody(
        private val context: Context,
        private val uri: Uri,
        private val mime: String,
        private val length: Long
    ) : RequestBody() {
        override fun contentType(): MediaType? = mime.toMediaTypeOrNull()

        override fun contentLength(): Long = if (length >= 0) length else -1L

        override fun writeTo(sink: BufferedSink) {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("无法读取所选文件")
            input.use { ins ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    sink.write(buf, 0, n)
                }
            }
        }
    }
}
