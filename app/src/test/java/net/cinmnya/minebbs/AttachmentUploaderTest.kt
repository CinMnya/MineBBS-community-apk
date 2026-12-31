package net.cinmnya.minebbs

import net.cinmnya.minebbs.data.AttachmentUploader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentUploaderTest {

    @Test
    fun parsesXenforoUploadSuccess() {
        val body = """
            {"success":true,"data":{"attachment_id":12345,"filename":"screenshot.png",
            "link":"/attachments/screenshot-png.12345/","thumbnail_url":"https://www.minebbs.com/data/attachments/1/12345.jpg"}}
        """.trimIndent()
        val a = AttachmentUploader.parseUploadResponse(body, "fallback.png")
        assertEquals("12345", a.id)
        assertEquals("screenshot.png", a.name)
        assertEquals("/attachments/screenshot-png.12345/", a.link)
        assertEquals("https://www.minebbs.com/data/attachments/1/12345.jpg", a.thumbUrl)
    }

    @Test
    fun parsesNestedUploadData() {
        val body = """{"success":true,"data":{"attachment":{"id":7,"filename":"a.zip","url":"https://www.minebbs.com/attachments/a.zip"}}}"""
        val a = AttachmentUploader.parseUploadResponse(body)
        assertEquals("7", a.id)
        assertEquals("a.zip", a.name)
        assertEquals("https://www.minebbs.com/attachments/a.zip", a.link)
        assertNull(a.thumbUrl)
    }

    @Test
    fun parsesChunkArrayResponse() {
        val body = """{"success":true,"data":[{"attachment_id":9,"filename":"b.txt"}]}"""
        val a = AttachmentUploader.parseUploadResponse(body, "b.txt")
        assertEquals("9", a.id)
        assertEquals("b.txt", a.name)
    }

    @Test
    fun reportsUploadErrorFromErrorsArray() {
        val body = """{"errors":[{"message":"文件过大，无法上传。"}]}"""
        val e = runCatching { AttachmentUploader.parseUploadResponse(body) }.exceptionOrNull()
        assertEquals("文件过大，无法上传。", e?.message)
    }

    @Test
    fun reportsUploadErrorWhenSuccessFalse() {
        val body = """{"success":false,"error":"不支持的文件类型"}"""
        val e = runCatching { AttachmentUploader.parseUploadResponse(body) }.exceptionOrNull()
        assertEquals("不支持的文件类型", e?.message)

        val blank = runCatching { AttachmentUploader.parseUploadResponse("""{"success":false}""") }.exceptionOrNull()
        assertTrue(blank?.message?.isNotBlank() == true)
    }

    @Test
    fun rejectsNonJsonBody() {
        val e = runCatching {
            AttachmentUploader.parseUploadResponse("<html><body>Something went wrong</body></html>")
        }.exceptionOrNull()
        assertTrue(e?.message?.contains("无法识别") == true)
    }

    @Test
    fun flowIdentifierStripsPunctuation() {
        assertEquals("86062-ssnjpg", AttachmentUploader.flowIdentifier(86062, "ssn.jpg"))
        assertEquals("1024-压缩包zip", AttachmentUploader.flowIdentifier(1024, "压缩包.zip"))
        assertEquals("10-file", AttachmentUploader.flowIdentifier(10, "!!!"))
    }
}
