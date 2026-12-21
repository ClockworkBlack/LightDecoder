package com.lightdecoder.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

/** An attachment's type and name come from what it holds when its label says nothing or the wrong picture. */
class AttachmentTypeTest {

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(60)
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()) + ByteArray(60)
    private val pdf = "%PDF-1.7\n".toByteArray() + ByteArray(55)

    private fun ftyp(major: String, vararg compatible: String): ByteArray {
        val brands = listOf(major, "\u0000\u0000\u0000\u0000") + compatible
        val body = "ftyp".toByteArray() + brands.joinToString("").toByteArray(Charsets.ISO_8859_1)
        val size = 4 + body.size
        val header = byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte())
        return header + body + ByteArray(32)
    }

    @Test
    fun aScreenshotSharedAsATmpFileWithNoTypeGoesAsTheJpegItIs() {
        // The owner's report: the iPhone got a ".tmp" it could not open, and the send failed.
        assertEquals(AttachmentType.Settled("image/jpeg", "share_131237.jpg"), AttachmentType.settle(jpeg, "application/octet-stream", "share_131237.tmp"))
        assertEquals(AttachmentType.Settled("image/jpeg", "share.jpg"), AttachmentType.settle(jpeg, "", "share.tmp"))
        assertEquals(AttachmentType.Settled("image/png", "Screenshot.png"), AttachmentType.settle(png, "*/*", "Screenshot"))
        assertEquals(AttachmentType.Settled("image/jpeg", "attachment.jpg"), AttachmentType.settle(jpeg, "", ""))
    }

    @Test
    fun aPictureLabelledAsAnotherPictureIsRelabelled() {
        assertEquals(AttachmentType.Settled("image/png", "IMG_1.png"), AttachmentType.settle(png, "image/jpeg", "IMG_1.jpg"))
        assertEquals(AttachmentType.Settled("image/jpeg", "a.jpg"), AttachmentType.settle(jpeg, "image/jpg", "a.jpg"))
    }

    @Test
    fun aFileWhoseLabelFitsIsSentAsItCame() {
        assertEquals(AttachmentType.Settled("image/jpeg", "IMG_2.JPEG"), AttachmentType.settle(jpeg, "image/jpeg", "IMG_2.JPEG"))
        assertEquals(AttachmentType.Settled("application/pdf", "doc.pdf"), AttachmentType.settle(pdf, "application/pdf", "doc.pdf"))
        // Content this does not know keeps its label and name.
        val text = "hello there, this is text".toByteArray()
        assertEquals(AttachmentType.Settled("text/plain", "notes.txt"), AttachmentType.settle(text, "text/plain", "notes.txt"))
        assertEquals(AttachmentType.Settled("application/vnd.ms-excel", "sheet.xls"), AttachmentType.settle(text, "application/vnd.ms-excel", "sheet.xls"))
        // Audio labelled as audio is not turned into anything else.
        assertEquals(AttachmentType.Settled("audio/mp4", "Audio Message.m4a"), AttachmentType.settle(ftyp("M4A ", "isom"), "audio/mp4", "Audio Message.m4a"))
        // Unreadable: as it came.
        assertEquals(AttachmentType.Settled("image/png", "a.png"), AttachmentType.settle(null as ByteArray?, "image/png", "a.png"))
    }

    @Test
    fun videosAndPdfsWithNoTypeAreKnownByTheirFirstBytes() {
        assertEquals("video/mp4", AttachmentType.sniff(ftyp("isom", "iso2", "mp41")))
        assertEquals("video/quicktime", AttachmentType.sniff(ftyp("qt  ")))
        assertEquals("video/3gpp", AttachmentType.sniff(ftyp("3gp5")))
        assertEquals("application/pdf", AttachmentType.sniff(pdf))
        assertNull(AttachmentType.sniff("plain".toByteArray()))
        assertEquals(AttachmentType.Settled("video/mp4", "clip.mp4"), AttachmentType.settle(ftyp("mp42"), "application/octet-stream", "clip.tmp"))
        assertEquals(AttachmentType.Settled("video/quicktime", "IMG_5.MOV"), AttachmentType.settle(ftyp("qt  "), "", "IMG_5.MOV"))
    }

    @Test
    fun aNameThatFitsItsTypeIsKept() {
        assertEquals("photo.jpeg", AttachmentType.nameFor("photo.jpeg", "image/jpeg"))
        assertEquals("clip.m4v", AttachmentType.nameFor("clip.m4v", "video/mp4"))
        assertEquals("IMG_1.heic", AttachmentType.nameFor("IMG_1.heic", "image/heif"))
        assertEquals("Place.loc.vcf", AttachmentType.nameFor("Place.loc.vcf", "text/x-vlocation"))
        // A type with no known extension: the name is left alone.
        assertEquals("song.flac", AttachmentType.nameFor("song.flac", "audio/flac"))
        // A dotted name whose last part is no extension keeps it and gains one.
        assertEquals("v1.2 final.jpg", AttachmentType.nameFor("v1.2 final", "image/jpeg"))
    }

    @Test
    fun aFileOnDiskIsReadForItsFirstBytesOnly() {
        val file = Files.createTempFile("share", ".tmp").toFile()
        try {
            file.writeBytes(jpeg + ByteArray(10_000))
            assertEquals("image/jpeg", AttachmentType.settle(file, "application/octet-stream", file.name).mime)
            file.writeBytes(byteArrayOf(0xFF.toByte()))
            assertEquals("application/octet-stream", AttachmentType.settle(file, "application/octet-stream", "x.tmp").mime)
        } finally {
            file.delete()
        }
    }
}
