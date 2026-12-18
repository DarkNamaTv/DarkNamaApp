package com.magickamy.liquid.feature.podcasts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.kxml2.io.KXmlParser

class PodcastParsingTest {
    private val rss = """<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" xmlns:podcast="https://podcastindex.org/namespace/1.0">
<channel>
  <title>Test Show</title>
  <link>https://example.com/</link>
  <description><![CDATA[A show about tests.]]></description>
  <language>en</language>
  <itunes:author>Jane Host</itunes:author>
  <itunes:new-feed-url>https://new.example.com/feed.xml</itunes:new-feed-url>
  <podcast:guid>ABC-123</podcast:guid>
  <image><url>https://example.com/rss-logo.png</url><title>Logo title</title></image>
  <itunes:image href="https://example.com/cover.jpg"/>
  <item>
    <title>Episode 2</title>
    <guid isPermaLink="false">ep-2</guid>
    <pubDate>Tue, 02 Jan 2024 10:00:00 +0000</pubDate>
    <itunes:duration>1:02:03</itunes:duration>
    <enclosure url="https://example.com/2.mp3" length="12345" type="audio/mpeg"/>
  </item>
  <item>
    <title>Episode 1</title>
    <pubDate>Mon, 01 Jan 2024 10:00:00 GMT</pubDate>
    <itunes:duration>90</itunes:duration>
    <enclosure url="https://example.com/1.mp3" type="audio/mpeg"/>
  </item>
  <item><title>No audio</title></item>
</channel></rss>"""

    @Test
    fun parsesChannelAndEpisodes() {
        val feed = RssParser.parse(KXmlParser(), rss.byteInputStream())
        assertEquals("Test Show", feed.title)
        assertEquals("Jane Host", feed.author)
        assertEquals("A show about tests.", feed.description)
        assertEquals("ABC-123", feed.podcastGuid)
        assertEquals("https://new.example.com/feed.xml", feed.newFeedUrl)
        assertEquals("https://example.com/cover.jpg", feed.imageUrl)
        assertEquals("https://example.com/", feed.link)
        assertEquals(2, feed.episodes.size)
        val e = feed.episodes[0]
        assertEquals("ep-2", e.guid)
        assertEquals(3723L, e.durationSec)
        assertEquals(12345L, e.lengthBytes)
        assertEquals(1704189600000L, e.publishedMs)
        assertEquals("https://example.com/1.mp3", feed.episodes[1].guid)
        assertEquals(90L, feed.episodes[1].durationSec)
    }


    @Test
    fun parsesAtomFeedAndEnclosureLinks() {
        val atom = """<?xml version="1.0"?>
          <feed xmlns="http://www.w3.org/2005/Atom" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
            <id>urn:uuid:show-1</id><title>Atom Show</title><subtitle>Atom description</subtitle>
            <author><name>Atom Host</name></author>
            <link rel="alternate" href="https://example.com/show"/><logo>https://example.com/logo.png</logo>
            <entry><id>urn:uuid:episode-1</id><title>First Atom Episode</title><summary>Episode summary</summary>
              <published>2024-01-02T10:00:00Z</published><itunes:duration>12:30</itunes:duration>
              <link rel="enclosure" href="https://example.com/episode.mp3" type="audio/mpeg" length="2048"/>
            </entry>
            <entry><title>Web-only entry</title><link rel="alternate" href="https://example.com/web"/></entry>
          </feed>"""
        val feed = RssParser.parse(KXmlParser(), atom.byteInputStream())
        assertEquals("Atom Show", feed.title)
        assertEquals("Atom description", feed.description)
        assertEquals("Atom Host", feed.author)
        assertEquals("https://example.com/show", feed.link)
        assertEquals("https://example.com/logo.png", feed.imageUrl)
        assertEquals(1, feed.episodes.size)
        val episode = feed.episodes.single()
        assertEquals("urn:uuid:episode-1", episode.guid)
        assertEquals("First Atom Episode", episode.title)
        assertEquals("Episode summary", episode.description)
        assertEquals("https://example.com/episode.mp3", episode.enclosureUrl)
        assertEquals("audio/mpeg", episode.mimeType)
        assertEquals(2048L, episode.lengthBytes)
        assertEquals(750L, episode.durationSec)
        assertEquals(1704189600000L, episode.publishedMs)
    }

    @Test
    fun durationAndDateEdgeCases() {
        assertEquals(750L, RssParser.parseDuration("12:30"))
        assertNull(RssParser.parseDuration("abc"))
        assertNull(RssParser.parseDate("not a date"))
    }

    @Test
    fun feedKeyIsStable() {
        assertEquals(FeedKey.of("http://Example.com/feed/"), FeedKey.of("https://example.com/feed"))
        assertNotEquals(FeedKey.of("https://example.com/a"), FeedKey.of("https://example.com/b"))
        assertEquals("guid:abc-123", FeedKey.of("https://x.com", " ABC-123 "))
    }

    @Test
    fun opmlRoundTripAndNesting() {
        val text = """<opml version="2.0"><body>
          <outline text="Tech"><outline type="rss" text="A &amp; B" xmlUrl="https://a.com/feed"/>
          <outline type="rss" text="Dup" xmlUrl="http://a.com/feed/"/></outline>
          <outline type="rss" title="C" xmlUrl="https://c.com/rss"/></body></opml>"""
        val list = Opml.parse(KXmlParser(), text.byteInputStream())
        assertEquals(listOf("A & B", "C"), list.map { it.title })
        val again = Opml.parse(KXmlParser(), Opml.write(list).byteInputStream())
        assertEquals(list, again)
    }
}
