package com.magickamy.liquid.feature.podcasts.data

import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** RSS 2.0 and Atom 1.0 podcast feed parser. */
object RssParser {
    private val dateFormats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z",
        "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )

    fun parseDate(text: String?): Long? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        for (f in dateFormats) {
            val fmt = SimpleDateFormat(f, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = true
            }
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
        var title = ""
        var author: String? = null
        var description = ""
        var image: String? = null
        var rssImage: String? = null
        var link: String? = null
        var language: String? = null
        var pGuid: String? = null
        var newUrl: String? = null
        val episodes = ArrayList<PodcastEpisode>()

        var inItem = false
        var inEntry = false
        var inChannelImage = false
        var inFeedAuthor = false
        var iGuid = ""
        var iTitle = ""
        var iDesc = ""
        var encUrl: String? = null
        var encType: String? = null
        var encLen: Long? = null
        var iDur: Long? = null
        var iPub: Long? = null
        var iImage: String? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val name = parser.name
                when {
                    name == "item" -> {
                        inItem = true
                        iGuid = ""; iTitle = ""; iDesc = ""; encUrl = null; encType = null
                        encLen = null; iDur = null; iPub = null; iImage = null
                    }
                    name == "entry" -> {
                        inEntry = true
                        iGuid = ""; iTitle = ""; iDesc = ""; encUrl = null; encType = null
                        encLen = null; iDur = null; iPub = null; iImage = null
                    }
                    name == "image" && !inItem && !inEntry && parser.prefix == null -> inChannelImage = true
                    name == "enclosure" && (inItem || inEntry) -> {
                        encUrl = parser.getAttributeValue(null, "url")
                        encType = parser.getAttributeValue(null, "type")
                        encLen = parser.getAttributeValue(null, "length")?.toLongOrNull()
                    }
                    name == "link" && inEntry -> {
                        val rel = parser.getAttributeValue(null, "rel") ?: "alternate"
                        val href = parser.getAttributeValue(null, "href")
                        if (rel == "enclosure" && !href.isNullOrBlank()) {
                            encUrl = href
                            encType = parser.getAttributeValue(null, "type")
                            encLen = parser.getAttributeValue(null, "length")?.toLongOrNull()
                        } else if (rel == "alternate" && !href.isNullOrBlank() && iImage == null) {
                            // Entry links are not media; retained only when no enclosure exists.
                        }
                    }
                    name == "link" && !inItem && !inEntry && parser.prefix == null -> {
                        val href = parser.getAttributeValue(null, "href")
                        val rel = parser.getAttributeValue(null, "rel") ?: "alternate"
                        if (link == null && (rel == "alternate" || rel == "")) {
                            link = href ?: readText(parser)
                        }
                    }
                    name == "image" && parser.prefix == "itunes" -> {
                        val href = parser.getAttributeValue(null, "href")
                        if (inItem || inEntry) iImage = href else if (image == null) image = href
                    }
                    name == "new-feed-url" -> newUrl = readText(parser)
                    name == "guid" && parser.prefix == "podcast" && !inItem && !inEntry -> pGuid = readText(parser)
                    name == "guid" && inItem -> iGuid = readText(parser)
                    name == "id" && inEntry -> iGuid = readText(parser)
                    name == "title" -> {
                        val v = readText(parser)
                        if (inItem || inEntry) iTitle = v else if (!inChannelImage && title.isEmpty()) title = v
                    }
                    name == "description" || name == "subtitle" || (name == "summary" && parser.prefix == "itunes") || (name == "summary" && inEntry) || (name == "content" && inEntry) -> {
                        val v = readText(parser)
                        if (inItem || inEntry) { if (iDesc.isEmpty()) iDesc = v }
                        else if (description.isEmpty()) description = v
                    }
                    name == "author" && !inItem && !inEntry -> {
                        if (parser.prefix == "itunes") author = readText(parser) else inFeedAuthor = true
                    }
                    name == "name" && inFeedAuthor -> author = readText(parser)
                    name == "language" && !inItem && !inEntry -> language = readText(parser)
                    name == "url" && inChannelImage -> if (rssImage == null) rssImage = readText(parser)
                    name == "logo" && !inItem && !inEntry -> image = readText(parser)
                    name == "icon" && !inItem && !inEntry && image == null -> image = readText(parser)
                    name == "duration" && (inItem || inEntry) -> iDur = parseDuration(readText(parser))
                    (name == "pubDate" || name == "published" || name == "updated") && (inItem || inEntry) -> {
                        if (iPub == null || name == "published" || name == "pubDate") iPub = parseDate(readText(parser))
                        else readText(parser)
                    }
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (parser.name) {
                    "image" -> if (!inItem && !inEntry) inChannelImage = false
                    "author" -> inFeedAuthor = false
                    "item" -> if (inItem) {
                        inItem = false
                        appendEpisode(episodes, iGuid, iTitle, iDesc, encUrl, encType, encLen, iDur, iPub, iImage)
                    }
                    "entry" -> if (inEntry) {
                        inEntry = false
                        appendEpisode(episodes, iGuid, iTitle, iDesc, encUrl, encType, encLen, iDur, iPub, iImage)
                    }
                }
            }
            event = parser.next()
        }
        return PodcastFeed(title, author, description, image ?: rssImage, link, language, pGuid, newUrl, episodes)
    }

    private fun appendEpisode(
        episodes: MutableList<PodcastEpisode>, guid: String, title: String, description: String,
        url: String?, mimeType: String?, length: Long?, duration: Long?, published: Long?, image: String?,
    ) {
        if (!url.isNullOrBlank()) episodes += PodcastEpisode(
            guid = guid.ifBlank { url }, title = title, description = description,
            enclosureUrl = url.trim(), mimeType = mimeType, lengthBytes = length,
            durationSec = duration, publishedMs = published, imageUrl = image,
        )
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
