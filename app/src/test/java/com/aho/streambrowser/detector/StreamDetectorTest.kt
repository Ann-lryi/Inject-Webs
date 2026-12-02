package com.aho.streambrowser.detector

import com.aho.streambrowser.model.StreamType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One video is made of hundreds of media chunks (.ts). They must never be listed as hundreds
 * of separate "streams": only the playlists (master + variants) are streams.
 */
class StreamDetectorTest {

    private val base = "https://cdn.example.com/v"
    private val page = "https://example.com/watch"

    private val master = """#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS="mp4a.40.2,avc1.64001f",RESOLUTION=1280x720
hi/index.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=800000,CODECS="mp4a.40.2,avc1.42000d",RESOLUTION=640x360
lo/index.m3u8
"""

    private fun mediaPlaylist(chunks: Int) = buildString {
        append("#EXTM3U\n#EXT-X-TARGETDURATION:10\n")
        for (i in 1..chunks) append("#EXTINF:10.0,\nchunk_$i.ts\n")
        append("#EXT-X-ENDLIST\n")
    }

    @Test fun `variants of a master playlist are streams but chunks of a media playlist are not`() {
        val d = StreamDetector()
        d.scanManifestForStreams("$base/master.m3u8", master, "native_resp", page)
        d.scanManifestForStreams("$base/lo/index.m3u8", mediaPlaylist(200), "native_resp", page)

        assertEquals(3, d.streams.size) // master + 2 variants
        assertTrue(d.streams.none { it.url.endsWith(".ts") })
    }

    @Test fun `chunks requested after the playlist do not become streams`() {
        val d = StreamDetector()
        d.scanManifestForStreams("$base/lo/index.m3u8", mediaPlaylist(5), "native_resp", page)
        for (i in 1..50) d.reportFromJs("$base/lo/chunk_$i.ts", "network", "GET", page)

        assertEquals(1, d.streams.size)
        assertEquals("$base/lo/index.m3u8", d.streams.single().url)
    }

    @Test fun `chunks listed before the playlist are dropped when the playlist arrives`() {
        val d = StreamDetector()
        for (i in 1..10) d.reportFromJs("$base/lo/chunk_$i.ts", "network", "GET", page)
        d.scanManifestForStreams("$base/lo/index.m3u8", mediaPlaylist(10), "native_resp", page)

        assertEquals(listOf("$base/lo/index.m3u8"), d.streams.map { it.url })
    }

    @Test fun `chunks are still listed when no playlist is ever seen`() {
        val d = StreamDetector()
        d.reportFromJs("$base/lo/chunk_1.ts", "network", "GET", page)

        assertEquals(1, d.streams.size)
        assertEquals(StreamType.HLS, d.streams.single().type)
    }
}
