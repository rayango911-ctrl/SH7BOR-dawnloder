package com.sh7bor.downloader

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class ProvidersTest {
    private fun pick(u: String) = providers.first { it.handles(URI(u)) }
    @Test fun routing() {
        assertSame(YouTube, pick("https://m.youtube.com/watch?v=a"))
        assertSame(DirectFileProvider, pick("https://example.com/a.mp4"))
        assertSame(DirectFileProvider, pick("https://notx.com/a.mp4"))
    }
    @Test fun extraction() = assertEquals("https://a.com/v.mp4", extractUrl("see https://a.com/v.mp4."))
}
