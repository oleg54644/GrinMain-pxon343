package com.grinmain.proxy

import android.util.Base64
import android.util.Log
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Слушает SOCKS5 на 127.0.0.1:localPort.
 * Каждый CONNECT-запрос туннелируется через HTTP-прокси
 * методом HTTP CONNECT + Basic Auth.
 */
class Socks5Bridge(
    private val localPort: Int,
    private val upHost: String,
    private val upPort: Int,
    private val upUser: String,
    private val upPass: String
) {
    companion object {
        private const val TAG = "Socks5Bridge"
    }

    val bytesDown = AtomicLong(0)
    val bytesUp = AtomicLong(0)

    private val alive = AtomicBoolean(false)
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

    fun start() {
        if (alive.getAndSet(true)) return
        pool.execute {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("127.0.0.1", localPort))
                server = ss
                Log.i(TAG, "listening :$localPort -> $upHost:$upPort")
                while (alive.get()) {
                    val client = try { ss.accept() } catch (e: IOException) { break }
                    pool.execute { handle(client) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "server error: ${e.message}")
            }
        }
    }

    fun stop() {
        alive.set(false)
        try { server?.close() } catch (_: Exception) {}
        pool.shutdownNow()
    }

    // ── SOCKS5 handshake ──────────────────────────────────────────────────────

    private fun handle(client: Socket) {
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            val cin = client.getInputStream()
            val cout = client.getOutputStream()

            // greeting
            if (cin.read() != 0x05) { client.close(); return }
            val n = cin.read()
            val methods = ByteArray(n); readAll(cin, methods)
            cout.write(byteArrayOf(0x05, 0x00)); cout.flush() // no-auth

            // request
            cin.read() // ver
            val cmd = cin.read()
            cin.read() // rsv
            val atyp = cin.read()

            val host = when (atyp) {
                0x01 -> { val b = ByteArray(4); readAll(cin, b); "${b[0].toUByte()}.${b[1].toUByte()}.${b[2].toUByte()}.${b[3].toUByte()}" }
                0x03 -> { val len = cin.read(); val b = ByteArray(len); readAll(cin, b); String(b) }
                else -> { reply(cout, 0x08); client.close(); return }
            }
            val pb = ByteArray(2); readAll(cin, pb)
            val port = ((pb[0].toInt() and 0xFF) shl 8) or (pb[1].toInt() and 0xFF)

            if (cmd != 0x01) { reply(cout, 0x07); client.close(); return }

            // ── Connect upstream HTTP proxy ───────────────────────────────────
            upstream = Socket()
            upstream.connect(InetSocketAddress(upHost, upPort), 15_000)
            upstream.tcpNoDelay = true

            val uin = upstream.getInputStream()
            val uout = upstream.getOutputStream()

            val b64 = Base64.encodeToString("$upUser:$upPass".toByteArray(), Base64.NO_WRAP)
            val req = "CONNECT $host:$port HTTP/1.1\r\n" +
                    "Host: $host:$port\r\n" +
                    "Proxy-Authorization: Basic $b64\r\n" +
                    "Proxy-Connection: Keep-Alive\r\n\r\n"
            uout.write(req.toByteArray(Charsets.US_ASCII)); uout.flush()

            // read upstream HTTP response
            val status = readLine(uin)
            val ok = status != null && status.split(" ").getOrNull(1) == "200"
            while (true) { val l = readLine(uin) ?: break; if (l.isEmpty()) break }

            if (!ok) {
                Log.w(TAG, "upstream refused: $status")
                reply(cout, 0x05); client.close(); upstream.close(); return
            }

            reply(cout, 0x00)

            // ── Relay ─────────────────────────────────────────────────────────
            val t1 = Thread { pipe(cin, uout, bytesUp) }
            val t2 = Thread { pipe(uin, cout, bytesDown) }
            t1.start(); t2.start()
            t1.join(); t2.join()

        } catch (e: Exception) {
            Log.v(TAG, "conn closed: ${e.message}")
        } finally {
            try { client.close() } catch (_: Exception) {}
            try { upstream?.close() } catch (_: Exception) {}
        }
    }

    private fun pipe(from: InputStream, to: OutputStream, counter: AtomicLong) {
        val buf = ByteArray(8192)
        try {
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                to.write(buf, 0, n); to.flush()
                counter.addAndGet(n.toLong())
            }
        } catch (_: Exception) {}
    }

    private fun readAll(s: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = s.read(buf, off, buf.size - off)
            if (n < 0) throw IOException("EOF")
            off += n
        }
    }

    private fun readLine(s: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = s.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.trimEnd('\r').toString()
            sb.append(b.toChar())
        }
    }

    private fun reply(out: OutputStream, code: Int) {
        out.write(byteArrayOf(0x05, code.toByte(), 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        out.flush()
    }
}
