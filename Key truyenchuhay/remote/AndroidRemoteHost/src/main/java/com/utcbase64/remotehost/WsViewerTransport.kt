package com.utcbase64.remotehost

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

class WsViewerTransport(
    private val uri: URI,
    private val onBinary: (ByteArray) -> Unit
) {
    private val random = SecureRandom()
    private val sender = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ws-viewer-sender").apply { isDaemon = true }
    }
    @Volatile private var socket: Socket? = null
    @Volatile private var output: OutputStream? = null
    @Volatile private var running = true

    fun connect() {
        thread(name = "ws-viewer", isDaemon = true) {
            while (running) {
                try {
                    connectOnce()
                    sendText("HELLO phone-viewer")
                    readLoop()
                } catch (_: Exception) {
                    closeSocket()
                    Thread.sleep(1000)
                }
            }
        }
    }

    fun close() {
        running = false
        sender.shutdownNow()
        closeSocket()
    }

    fun closeWithControl(text: String) {
        if (!running) {
            close()
            return
        }
        running = false
        try {
            sender.execute {
                try {
                    sendText(text)
                    Thread.sleep(180)
                } catch (_: Exception) {
                } finally {
                    closeSocket()
                    sender.shutdownNow()
                }
            }
        } catch (_: Exception) {
            closeSocket()
            sender.shutdownNow()
        }
    }

    fun sendControl(text: String) {
        if (!running) return
        sender.execute { sendText(text) }
    }

    fun sendControlBlocking(text: String) {
        if (!running) return
        sendText(text)
    }

    private fun connectOnce() {
        val scheme = uri.scheme?.lowercase(Locale.US) ?: "ws"
        val host = uri.host ?: throw IOException("Missing host")
        val port = if (uri.port > 0) uri.port else if (scheme == "wss") 443 else 80
        val path = (if (uri.rawPath.isNullOrEmpty()) "/" else uri.rawPath) +
                (if (uri.rawQuery.isNullOrEmpty()) "" else "?${uri.rawQuery}")
        val nextSocket = if (scheme == "wss") {
            SSLSocketFactory.getDefault().createSocket(host, port) as Socket
        } else {
            Socket(host, port)
        }
        nextSocket.tcpNoDelay = true
        val key = Base64.encodeToString(ByteArray(16).also { random.nextBytes(it) }, Base64.NO_WRAP)
        val request = buildString {
            append("GET ").append(path).append(" HTTP/1.1\r\n")
            append("Host: ").append(host).append(':').append(port).append("\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: ").append(key).append("\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("X-Remote-Role: viewer\r\n")
            append("\r\n")
        }
        nextSocket.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
        nextSocket.getOutputStream().flush()
        val response = readHttpHeader(DataInputStream(nextSocket.getInputStream()))
        if (!response.startsWith("HTTP/1.1 101") && !response.startsWith("HTTP/1.0 101")) {
            nextSocket.close()
            throw IOException("WebSocket upgrade failed")
        }
        socket = nextSocket
        output = nextSocket.getOutputStream()
    }

    private fun readLoop() {
        val input = DataInputStream(socket?.getInputStream() ?: return)
        while (running && socket?.isClosed == false) {
            val first = input.readUnsignedByte()
            val second = input.readUnsignedByte()
            val opcode = first and 0x0F
            var length = second and 0x7F
            if (length == 126) length = input.readUnsignedShort()
            else if (length == 127) {
                val longLength = input.readLong()
                if (longLength > Int.MAX_VALUE) throw IOException("Frame too large")
                length = longLength.toInt()
            }
            val masked = second and 0x80 != 0
            val mask = if (masked) ByteArray(4).also { input.readFully(it) } else null
            val payload = ByteArray(length)
            input.readFully(payload)
            if (mask != null) {
                for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
            when (opcode) {
                0x2 -> onBinary(payload)
                0x8 -> return
                0x9 -> sendFrame(0xA, payload)
            }
        }
    }

    private fun sendText(text: String) = sendFrame(0x1, text.toByteArray(Charsets.UTF_8))

    private fun sendFrame(opcode: Int, payload: ByteArray) {
        val currentOutput = output ?: return
        try {
            synchronized(this) {
                currentOutput.write(0x80 or opcode)
                when {
                    payload.size < 126 -> currentOutput.write(0x80 or payload.size)
                    payload.size <= 65535 -> {
                        currentOutput.write(0x80 or 126)
                        currentOutput.write(ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN).putShort(payload.size.toShort()).array())
                    }
                    else -> {
                        currentOutput.write(0x80 or 127)
                        currentOutput.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(payload.size.toLong()).array())
                    }
                }
                val mask = ByteArray(4).also { random.nextBytes(it) }
                currentOutput.write(mask)
                val masked = ByteArray(payload.size)
                for (i in payload.indices) masked[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                currentOutput.write(masked)
                currentOutput.flush()
            }
        } catch (_: Exception) {
            closeSocket()
        }
    }

    private fun readHttpHeader(input: DataInputStream): String {
        val output = ByteArrayOutputStream()
        var state = 0
        while (output.size() <= 8192) {
            val value = input.read()
            if (value < 0) break
            output.write(value)
            state = when {
                state == 0 && value == '\r'.code -> 1
                state == 1 && value == '\n'.code -> 2
                state == 2 && value == '\r'.code -> 3
                state == 3 && value == '\n'.code -> 4
                else -> 0
            }
            if (state == 4) break
        }
        return output.toString(Charsets.US_ASCII.name())
    }

    private fun closeSocket() {
        output = null
        try { socket?.close() } catch (_: IOException) {}
        socket = null
    }
}
