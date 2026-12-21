package com.lightdecoder.chat

import com.lightdecoder.heif.ImageSniffer
import com.lightdecoder.imessage.direct.DirectMedia
import java.io.File

/**
 * The type and name an attachment is sent under, decided by what the file holds as well as by what
 * the app that gave it said.
 *
 * Some apps share a picture as a temporary file ("share_123.tmp") with no type, or as "any data".
 * Sent like that, the other phone gets a file it cannot open: an iPhone shows a ".tmp" to download
 * that never opens, and the send can fail. So the first bytes are read. A picture, video or PDF
 * goes with its real type and a name that ends in the matching extension. A picture labelled as
 * another kind of picture is relabelled the same way.
 */
object AttachmentType {

    /** What an attachment is sent as. */
    data class Settled(val mime: String, val name: String)

    private const val HEAD_BYTES = 64

    /** Pictures whose label is corrected when the content is one of them and the label says another. */
    private val STILL_IMAGES = setOf("image/jpeg", "image/png", "image/gif", "image/webp", "image/heic")

    /**
     * The type and name to send [file] under, given the type ([mime]) and name ([name]) it came
     * with. Never throws: a file that cannot be read keeps what it came with.
     */
    fun settle(file: File, mime: String, name: String): Settled {
        val head = try {
            readHead(file)
        } catch (e: Exception) {
            null
        }
        return settle(head, mime, name)
    }

    /** As [settle] for a file whose first bytes are [head] (null when they could not be read). */
    fun settle(head: ByteArray?, mime: String, name: String): Settled {
        val given = mime.substringBefore(';').trim().lowercase()
        val sniffed = head?.let(::sniff)
        val type = when {
            sniffed == null -> mime
            isUnclear(given) -> sniffed
            // A picture labelled as another picture (a PNG called image/jpeg): the content wins.
            sniffed in STILL_IMAGES && given.startsWith("image/") && given != sniffed && !bothHeif(given, sniffed) -> sniffed
            else -> mime
        }
        return Settled(type, nameFor(name, type))
    }

    /** The type the first bytes of a file show, or null when they show none this knows. */
    fun sniff(head: ByteArray): String? {
        when (val ext = ImageSniffer.extensionFor(head, null)) {
            "jpg", "png", "gif", "webp", "heic", "heics", "avif" -> return ImageSniffer.mimeFor(ext)
        }
        val brands = ImageSniffer.ftypBrands(head)
        if (brands.isNotEmpty()) {
            val major = brands.first()
            return when {
                major == "qt  " -> "video/quicktime"
                major.startsWith("3g2") -> "video/3gpp2"
                major.startsWith("3gp") || major.startsWith("3gg") -> "video/3gpp"
                major == "M4A " || major == "M4B " -> "audio/mp4"
                else -> "video/mp4"
            }
        }
        if (head.size >= 5 && String(head, 0, 5, Charsets.ISO_8859_1) == "%PDF-") return "application/pdf"
        return null
    }

    /**
     * [name] with the extension of [mime] when its own extension stands for another type or
     * there is none ("share_123.tmp" sent as a JPEG becomes "share_123.jpg"). A name for a type
     * this knows no extension for is kept as it is; a blank name becomes "attachment.<ext>".
     */
    fun nameFor(name: String, mime: String): String {
        val clean = name.trim()
        val wanted = DirectMedia.extensionFor(mime, "")
        if (wanted == "bin") return clean.ifEmpty { "attachment" }
        val type = mime.substringBefore(';').trim().lowercase()
        val ofName = DirectMedia.mimeOfName(clean)
        if (ofName != null && (ofName == type || sameKind(ofName, type))) return clean
        val ext = clean.substringAfterLast('.', "")
        val hasExtension = ext.isNotEmpty() && ext.length <= 8 && ext.all { it.isLetterOrDigit() }
        val base = (if (hasExtension) clean.substringBeforeLast('.') else clean).trim().trimEnd('.').ifEmpty { "attachment" }
        return "$base.$wanted"
    }

    /** A type that says nothing of what the file is: none, a wildcard, or "any data". */
    private fun isUnclear(mime: String): Boolean = mime.isEmpty() || !DirectMedia.isSpecific(mime) ||
        mime == "application/octet-stream" || mime == "application/x-binary" || mime == "binary/octet-stream"

    private fun bothHeif(a: String, b: String) = a.startsWith("image/hei") && b.startsWith("image/hei")

    /** Names that already fit: ".heic" for image/heif, ".jpeg"/".jpg", ".m4v" for MP4, and the like. */
    private fun sameKind(a: String, b: String) = bothHeif(a, b) ||
        (a == "video/mp4" && b == "video/mp4") || (a == "audio/mp4" && b == "audio/x-m4a") || (a == "text/vcard" && b == "text/x-vcard")

    private fun readHead(file: File): ByteArray? {
        if (!file.isFile) return null
        val head = ByteArray(HEAD_BYTES)
        val read = file.inputStream().use { input ->
            var total = 0
            while (total < head.size) {
                val n = input.read(head, total, head.size - total)
                if (n < 0) break
                total += n
            }
            total
        }
        return if (read == head.size) head else head.copyOf(read)
    }
}
