package com.sh7bor.downloader

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class Media(val url: String, val name: String, val mime: String, val bytes: Long)

/** Add a platform by implementing this and listing it in [providers]. Call off the main thread. */
interface MediaProvider {
    fun handles(uri: URI): Boolean
    fun analyze(url: String): Media?
}

/** Recognized but NOT supported: no authorized download route is implemented. */
open class UnsupportedPlatform(val label: String, private vararg val hosts: String) : MediaProvider {
    override fun handles(uri: URI): Boolean {
        val h = uri.host?.lowercase() ?: return false
        return hosts.any { h == it || h.endsWith(".$it") }
    }
    override fun analyze(url: String): Media? = null
}
object YouTube : UnsupportedPlatform("YouTube", "youtube.com", "youtu.be")
object Instagram : UnsupportedPlatform("Instagram", "instagram.com")
object Facebook : UnsupportedPlatform("Facebook", "facebook.com", "fb.watch")
object TikTok : UnsupportedPlatform("TikTok", "tiktok.com")
object Twitter : UnsupportedPlatform("X", "x.com", "twitter.com")

object DirectFileProvider : MediaProvider {
    override fun handles(uri: URI) = uri.scheme.equals("https", true) && uri.host != null

    override fun analyze(url: String): Media? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "HEAD"
            c.connectTimeout = 15000
            c.readTimeout = 15000
            val mime = c.contentType?.substringBefore(';')?.trim() ?: return null
            if (c.responseCode != 200 || !(mime.startsWith("video/") || mime.startsWith("audio/"))) return null
            val name = c.url.path.substringAfterLast('/')
                .replace(Regex("[^\\p{L}\\p{N}._-]"), "_").takeLast(80).ifBlank { "media" }
            return Media(c.url.toString(), name, mime, c.contentLengthLong)
        } finally { c.disconnect() }
    }
}

val providers: List<MediaProvider> = listOf(YouTube, Instagram, Facebook, TikTok, Twitter, DirectFileProvider)

fun extractUrl(text: String): String? = Regex("https://\\S+").find(text)?.value?.trimEnd('.', ',', ')', '،')
