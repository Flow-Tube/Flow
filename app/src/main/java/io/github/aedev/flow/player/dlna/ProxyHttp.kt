package io.github.aedev.flow.player.dlna

import java.io.InputStream
import java.io.OutputStream

/** The plain HTTP/1.1 pieces [StreamProxyServer] answers its clients with. */
internal object ProxyHttp {
    fun servePlaylist(
        output: OutputStream,
        playlist: String,
        head: Boolean,
    ) {
        val bytes = playlist.toByteArray(Charsets.UTF_8)
        val headers =
            buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: application/vnd.apple.mpegurl\r\n")
                append("Content-Length: ${bytes.size}\r\n")
                append("Access-Control-Allow-Origin: *\r\n")
                append("Connection: close\r\n")
                append("\r\n")
            }
        output.write(headers.toByteArray())
        if (!head) output.write(bytes)
        output.flush()
    }

    fun sendError(
        output: OutputStream,
        code: Int,
        message: String,
    ) {
        val response = "HTTP/1.1 $code $message\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        try {
            output.write(response.toByteArray())
            output.flush()
        } catch (_: Exception) {
        }
    }

    fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\r'.code) {
                val next = input.read()
                if (next == '\n'.code) return sb.toString()
                sb.append('\r')
                if (next != -1) sb.append(next.toChar())
            } else {
                sb.append(b.toChar())
            }
        }
    }
}
