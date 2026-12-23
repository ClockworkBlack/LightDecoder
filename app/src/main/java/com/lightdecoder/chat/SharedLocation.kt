package com.lightdecoder.chat

import com.lightdecoder.imessage.direct.DirectMedia
import java.io.File
import java.net.URLDecoder
import java.util.Locale

/**
 * A location someone sent (an iPhone's "Send My Current Location"): a small contact file named
 * "Current Location.loc.vcf" whose web address is an Apple Maps link with the coordinates in it.
 * Only the coordinates and the name are taken from it. The address itself is the sender's to
 * choose, so it is never opened: the map is opened with an address made here.
 *
 * Live sharing (Find My) is something else: it needs an Apple Account, and nothing here reads it.
 */
object SharedLocation {

    /** Where it is, in degrees, and what the sender's phone called it (may be empty). */
    data class Place(val latitude: Double, val longitude: Double, val name: String) {
        private val point: String get() = String.format(Locale.ROOT, "%.6f,%.6f", latitude, longitude)

        /** For a maps app: the point with a pin on it, named. */
        fun geoUri(): String = "geo:$point?q=$point" + (if (name.isEmpty()) "" else "(" + encode(name) + ")")

        /** For a phone with no maps app: the same point in the browser. */
        fun webUri(): String = "https://www.google.com/maps/search/?api=1&query=" + encode(point)
    }

    /** Whether an attachment of type [mime], named [name], is a location. */
    fun isLocation(mime: String, name: String): Boolean =
        mime.substringBefore(';').trim().equals(MIME, ignoreCase = true) || DirectMedia.mimeOfName(name) == MIME

    /** What the location's card is called: its file's name without the ".loc.vcf", or empty. */
    fun title(fileName: String): String =
        fileName.trim().replace(EXTENSION, "").trim()

    /** The place in [file], or null when it holds none (or is far larger than such a file is). */
    fun read(file: File): Place? = try {
        if (file.length() > MAX_BYTES) null else parse(file.readText())
    } catch (e: java.io.IOException) {
        null
    }

    /** The place in the contact file [vcard], or null when it names no valid coordinates. */
    fun parse(vcard: String): Place? {
        // A long line goes on in the next one, which then starts with a space or a tab.
        val lines = vcard.replace(FOLD, "").lines()
        val (latitude, longitude) = lines.filter { property(it) == "URL" }
            .firstNotNullOfOrNull { coordinates(unescape(it.substringAfter(':'))) } ?: return null
        val name = lines.firstOrNull { property(it) == "FN" }?.substringAfter(':')?.let(::unescape).orEmpty()
        return Place(latitude, longitude, name.filterNot { it.isISOControl() }.trim().take(MAX_NAME))
    }

    /** A line's property without its group and parameters: "URL" for "item1.URL;type=pref:http...". */
    private fun property(line: String): String =
        line.substringBefore(':', "").substringBefore(';').substringAfterLast('.').trim().uppercase(Locale.ROOT)

    /** "ll" (or "coordinate", or a "q" that is a point) of a maps address. */
    private fun coordinates(url: String): Pair<Double, Double>? {
        val query = url.substringAfter('?', "").substringBefore('#').split('&')
            .associate { it.substringBefore('=') to decode(it.substringAfter('=', "")) }
        return KEYS.firstNotNullOfOrNull { key -> query[key]?.let(::point) }
    }

    private fun point(text: String): Pair<Double, Double>? {
        val (lat, lon) = POINT.matchEntire(text.trim())?.destructured ?: return null
        val latitude = lat.toDoubleOrNull() ?: return null
        val longitude = lon.toDoubleOrNull() ?: return null
        return if (latitude in -90.0..90.0 && longitude in -180.0..180.0) latitude to longitude else null
    }

    private fun unescape(value: String): String = value.trim().replace(ESCAPED, "$1")

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (e: IllegalArgumentException) {
        ""
    }

    private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private const val MIME = "text/x-vlocation"
    private const val MAX_BYTES = 256L * 1024
    private const val MAX_NAME = 100
    private val KEYS = listOf("ll", "coordinate", "q")
    private val EXTENSION = Regex("(\\.loc)?\\.vcf$", RegexOption.IGNORE_CASE)
    private val FOLD = Regex("\\r?\\n[ \\t]")
    private val ESCAPED = Regex("\\\\([,;:\\\\])")
    private val POINT = Regex("([+-]?\\d{1,3}(?:\\.\\d+)?)\\s*,\\s*([+-]?\\d{1,3}(?:\\.\\d+)?)")
}
