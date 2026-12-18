package com.magickamy.liquid.feature.podcasts.data

import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

data class OpmlEntry(val title: String, val feedUrl: String)

object Opml {
    /** Collects every outline that has an xmlUrl, at any nesting depth (folders are ignored). */
    fun parse(parser: XmlPullParser, input: InputStream): List<OpmlEntry> {
        parser.setInput(input, null)
        val out = LinkedHashMap<String, OpmlEntry>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "outline") {
                val url = parser.getAttributeValue(null, "xmlUrl")?.trim()
                if (!url.isNullOrEmpty()) {
                    val title = parser.getAttributeValue(null, "title")
                        ?: parser.getAttributeValue(null, "text") ?: url
                    out.putIfAbsent(FeedKey.normalizeUrl(url), OpmlEntry(title, url))
                }
            }
            event = parser.next()
        }
        return out.values.toList()
    }

    fun write(entries: List<OpmlEntry>, title: String = "DarkNama podcasts"): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">\n  <head><title>")
            .append(esc(title)).append("</title></head>\n  <body>\n")
        for (e in entries) {
            sb.append("    <outline type=\"rss\" text=\"").append(esc(e.title))
                .append("\" title=\"").append(esc(e.title))
                .append("\" xmlUrl=\"").append(esc(e.feedUrl)).append("\"/>\n")
        }
        sb.append("  </body>\n</opml>\n")
        return sb.toString()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;")
}
