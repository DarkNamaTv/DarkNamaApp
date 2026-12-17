package com.dark.darknama.feature.podcasts.data

import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Podcast RSS parser. The caller supplies the pull parser, so JVM tests can use kxml. */
object RssParser {
    private val dateFormats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )

    fun parseDate(text: String?): Long? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        for (f in dateFormats) {
            val fmt = SimpleDateFormat(f, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = true }
            val d = runCatching { fmt.parse(t) }.getOrNull()
            if (d != null) return d.time
        }
        return null
    }

    /** "1:02:03", "12:30" or plain seconds. */
    fun parseDuration(text: String?): Long? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        val parts = t.split(":")
        if (parts.size > 3) return null
        var total = 0.0
        for (p in parts) total = total * 60 + (p.toDoubleOrNull() ?: return null)
        return total.toLong()
    }

    fun parse(parser: XmlPullParser, input: InputStream): PodcastFeed {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        var title = ""; var author: String? = null; var description = ""; var image: String? = null; var rssImage: String? = null
        var link: String? = null; var language: String? = null; var pGuid: String? = null; var newUrl: String? = null
        val episodes = ArrayList<PodcastEpisode>()

        var inItem = false
        var iGuid = ""; var iTitle = ""; var iDesc = ""; var encUrl: String? = null; var encType: String? = null
        var encLen: Long? = null; var iDur: Long? = null; var iPub: Long? = null; var iImage: String? = null
        var inChannelImage = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val name = parser.name
                when {
                    name == "item" -> {
                        inItem = true; iGuid = ""; iTitle = ""; iDesc = ""; encUrl = null; encType = null
                        encLen = null; iDur = null; iPub = null; iImage = null
                    }
                    name == "image" && !inItem && parser.prefix == null -> inChannelImage = true
                    name == "enclosure" && inItem -> {
                        encUrl = parser.getAttributeValue(null, "url")
                        encType = parser.getAttributeValue(null, "type")
                        encLen = parser.getAttributeValue(null, "length")?.toLongOrNull()
                    }
                    name == "image" && parser.prefix == "itunes" -> {
                        val href = parser.getAttributeValue(null, "href")
                        if (inItem) iImage = href else if (image == null) image = href
                    }
                    name == "new-feed-url" -> newUrl = readText(parser)
                    name == "guid" && parser.prefix == "podcast" && !inItem -> pGuid = readText(parser)
                    name == "guid" && inItem -> iGuid = readText(parser)
                    name == "title" -> {
                        val v = readText(parser)
                        if (inItem) iTitle = v else if (!inChannelImage && title.isEmpty()) title = v
                    }
                    name == "description" || (name == "summary" && parser.prefix == "itunes") -> {
                        val v = readText(parser)
                        if (inItem) { if (iDesc.isEmpty()) iDesc = v } else if (description.isEmpty()) description = v
                    }
                    name == "author" && parser.prefix == "itunes" && !inItem -> author = readText(parser)
                    name == "language" && !inItem -> language = readText(parser)
                    name == "link" && !inItem && !inChannelImage && parser.prefix == null -> if (link == null) link = readText(parser)
                    name == "url" && inChannelImage -> if (rssImage == null) rssImage = readText(parser)
                    name == "duration" && inItem -> iDur = parseDuration(readText(parser))
                    name == "pubDate" && inItem -> iPub = parseDate(readText(parser))
                }
            } else if (event == XmlPullParser.END_TAG) {
                val name = parser.name
                if (name == "image" && !inItem) inChannelImage = false
                if (name == "item" && inItem) {
                    inItem = false
                    val url = encUrl
                    if (!url.isNullOrBlank()) {
                        episodes += PodcastEpisode(
                            guid = iGuid.ifBlank { url },
                            title = iTitle, description = iDesc, enclosureUrl = url.trim(),
                            mimeType = encType, lengthBytes = encLen, durationSec = iDur,
                            publishedMs = iPub, imageUrl = iImage,
                        )
                    }
                }
            }
            event = parser.next()
        }
        return PodcastFeed(title, author, description, image ?: rssImage, link, language, pGuid, newUrl, episodes)
    }

    /** Reads element text and leaves the parser on the matching end tag. */
    private fun readText(parser: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> sb.append(parser.text)
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return sb.toString().trim()
            }
        }
        return sb.toString().trim()
    }
}
