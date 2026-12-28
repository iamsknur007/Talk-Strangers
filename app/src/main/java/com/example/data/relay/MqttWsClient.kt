package com.example.data.relay

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class MqttPacket(
    val topic: String,
    val payload: String,
)

/**
 * Lightweight MQTT v3.1.1 over WebSocket (Sec-WebSocket-Protocol: mqtt) client.
 * Requires zero signup and zero API keys, and talks byte-for-byte identically to the Web client.
 */
class MqttWsClient(
    private val scope: CoroutineScope,
    private val clientIdPrefix: String,
) {
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val brokers = listOf(
        "wss://broker.emqx.io:8084/mqtt",
        "wss://broker.hivemq.com:8884/mqtt",
        "wss://test.mosquitto.org:8081/mqtt"
    )

    private var brokerIndex = 0
    private var webSocket: WebSocket? = null
    private var pingJob: Job? = null
    private var reconnectJob: Job? = null
    private var manuallyClosed = false
    private val packetIdGen = AtomicInteger(1)
    private val activeTopics: MutableSet<String> = Collections.synchronizedSet(LinkedHashSet())

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _incoming = MutableSharedFlow<MqttPacket>(extraBufferCapacity = 128)
    val incoming: SharedFlow<MqttPacket> = _incoming.asSharedFlow()

    fun connect() {
        manuallyClosed = false
        if (_connected.value || webSocket != null) return
        openSocket()
    }

    private fun openSocket() {
        if (manuallyClosed) return
        val url = brokers[brokerIndex % brokers.size]
        val request = Request.Builder()
            .url(url)
            .header("Sec-WebSocket-Protocol", "mqtt")
            .build()

        val clientId = "${clientIdPrefix}_${(1000..9999).random()}".take(23)
        webSocket = okHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(buildConnectPacket(clientId).toByteString())
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                parseFrames(webSocket, bytes.toByteArray())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "Relay socket failure on $url: ${t.message}")
                handleDisconnect(rotateBroker = true)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handleDisconnect(rotateBroker = false)
            }
        })
    }

    private fun handleDisconnect(rotateBroker: Boolean) {
        _connected.value = false
        pingJob?.cancel()
        webSocket = null
        if (manuallyClosed) return
        if (rotateBroker) {
            brokerIndex = (brokerIndex + 1) % brokers.size
        }
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(1500L)
            if (!manuallyClosed && webSocket == null) {
                openSocket()
            }
        }
    }

    fun subscribe(topic: String) {
        activeTopics.add(topic)
        val ws = webSocket
        if (_connected.value && ws != null) {
            ws.send(buildSubscribePacket(nextPacketId(), topic).toByteString())
        }
    }

    fun unsubscribe(topic: String) {
        activeTopics.remove(topic)
        val ws = webSocket
        if (_connected.value && ws != null) {
            ws.send(buildUnsubscribePacket(nextPacketId(), topic).toByteString())
        }
    }

    fun publish(topic: String, payloadJson: String): Boolean {
        val ws = webSocket
        if (!_connected.value || ws == null) {
            connect()
            return false
        }
        return ws.send(buildPublishPacket(topic, payloadJson).toByteString())
    }

    fun close() {
        manuallyClosed = true
        pingJob?.cancel()
        reconnectJob?.cancel()
        _connected.value = false
        try {
            webSocket?.send(byteArrayOf(0xE0.toByte(), 0x00).toByteString())
            webSocket?.close(1000, "Done")
        } catch (_: Exception) {
        }
        webSocket = null
    }

    private fun startPingLoop(ws: WebSocket) {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive && _connected.value) {
                delay(20_000L)
                if (_connected.value) {
                    ws.send(byteArrayOf(0xC0.toByte(), 0x00).toByteString())
                }
            }
        }
    }

    private fun parseFrames(ws: WebSocket, data: ByteArray) {
        var pos = 0
        while (pos < data.size) {
            val header = data[pos].toInt() and 0xFF
            var multiplier = 1
            var remLen = 0
            var idx = pos + 1
            var encodedByte: Int
            do {
                if (idx >= data.size) return
                encodedByte = data[idx].toInt() and 0xFF
                remLen += (encodedByte and 127) * multiplier
                multiplier *= 128
                idx++
            } while ((encodedByte and 128) != 0)

            val packetEnd = idx + remLen
            if (packetEnd > data.size) return

            when (header and 0xF0) {
                0x20 -> { // CONNACK
                    val rc = if (remLen >= 2) data[idx + 1].toInt() and 0xFF else 0
                    if (rc == 0) {
                        _connected.value = true
                        startPingLoop(ws)
                        val snapshot = synchronized(activeTopics) { activeTopics.toList() }
                        snapshot.forEach { t ->
                            ws.send(buildSubscribePacket(nextPacketId(), t).toByteString())
                        }
                    } else {
                        handleDisconnect(rotateBroker = true)
                    }
                }
                0x30 -> { // PUBLISH
                    val qos = (header shr 1) and 0x03
                    if (idx + 2 <= packetEnd) {
                        val topicLen = ((data[idx].toInt() and 0xFF) shl 8) or (data[idx + 1].toInt() and 0xFF)
                        val topicStart = idx + 2
                        val topicEnd = topicStart + topicLen
                        if (topicEnd <= packetEnd) {
                            val topic = String(data, topicStart, topicLen, Charsets.UTF_8)
                            var payloadStart = topicEnd
                            if (qos > 0 && payloadStart + 2 <= packetEnd) {
                                val pidHi = data[payloadStart]
                                val pidLo = data[payloadStart + 1]
                                payloadStart += 2
                                if (qos == 1) {
                                    ws.send(byteArrayOf(0x40, 0x02, pidHi, pidLo).toByteString())
                                }
                            }
                            if (payloadStart <= packetEnd) {
                                val payload = String(data, payloadStart, packetEnd - payloadStart, Charsets.UTF_8)
                                _incoming.tryEmit(MqttPacket(topic = topic, payload = payload))
                            }
                        }
                    }
                }
            }
            pos = packetEnd
        }
    }

    private fun nextPacketId(): Int {
        val next = packetIdGen.getAndUpdate { cur -> if (cur >= 65000) 1 else cur + 1 }
        return next
    }

    private fun buildConnectPacket(clientId: String): ByteArray {
        val body = ByteArrayOutputStream()
        writeUtf8(body, "MQTT")
        body.write(0x04) // MQTT 3.1.1
        body.write(0x02) // Clean session
        body.write(0x00)
        body.write(0x1E) // Keep alive 30s
        writeUtf8(body, clientId)
        return wrapFixedHeader(0x10, body.toByteArray())
    }

    private fun buildSubscribePacket(packetId: Int, topic: String): ByteArray {
        val body = ByteArrayOutputStream()
        body.write((packetId shr 8) and 0xFF)
        body.write(packetId and 0xFF)
        writeUtf8(body, topic)
        body.write(0x00) // QoS 0
        return wrapFixedHeader(0x82, body.toByteArray())
    }

    private fun buildUnsubscribePacket(packetId: Int, topic: String): ByteArray {
        val body = ByteArrayOutputStream()
        body.write((packetId shr 8) and 0xFF)
        body.write(packetId and 0xFF)
        writeUtf8(body, topic)
        return wrapFixedHeader(0xA2, body.toByteArray())
    }

    private fun buildPublishPacket(topic: String, payload: String): ByteArray {
        val body = ByteArrayOutputStream()
        writeUtf8(body, topic)
        body.write(payload.toByteArray(Charsets.UTF_8))
        return wrapFixedHeader(0x30, body.toByteArray())
    }

    private fun writeUtf8(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        out.write((bytes.size shr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun wrapFixedHeader(packetType: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(body.size + 5)
        out.write(packetType)
        var x = body.size
        do {
            var encoded = x % 128
            x /= 128
            if (x > 0) encoded = encoded or 0x80
            out.write(encoded)
        } while (x > 0)
        out.write(body)
        return out.toByteArray()
    }

    private companion object {
        const val TAG = "MqttWsClient"
    }
}
