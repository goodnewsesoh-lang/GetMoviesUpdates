package com.getmovies.updates

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

object Net {
    private const val AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"

    class Response(val code: Int, val body: ByteArray, val etag: String, val modified: String)

    fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Int = 5_000_000,
        stopAtLimit: Boolean = false
    ): Response {
        var address = url
        repeat(5) {
            val c = URL(address).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 12_000
                c.readTimeout = 15_000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", AGENT)
                c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                for ((k, v) in headers) if (v.isNotEmpty()) c.setRequestProperty(k, v)
                val code = c.responseCode
                if (code in 300..399 && code != 304) {
                    val next = c.getHeaderField("Location") ?: throw IOException("Redirect without address")
                    address = URL(URL(address), next).toString().replaceFirst("http://", "https://")
                } else if (code == 304) {
                    return Response(code, ByteArray(0), "", "")
                } else if (code in 200..299) {
                    val body = c.inputStream.use { read(it, maxBytes, stopAtLimit) }
                    return Response(code, body, c.getHeaderField("ETag") ?: "",
                        c.getHeaderField("Last-Modified") ?: "")
                } else {
                    throw IOException("The site answered $code")
                }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun read(input: InputStream, max: Int, stopAtLimit: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > max) {
                if (stopAtLimit) break
                throw IOException("File too large")
            }
        }
        return out.toByteArray()
    }
}
