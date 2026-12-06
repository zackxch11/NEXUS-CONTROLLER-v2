package com.nexus.controller.networking

import android.os.Build
import com.nexus.controller.controller.GamepadState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.*
import okhttp3.*
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class ConnectionStatus { DISCONNECTED, CONNECTING, PAIRING, CONNECTED, RECONNECTING, ERROR }

data class ConnectionTelemetry(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val latencyMs: Double = 0.0,
    val actualRateHz: Int = 60,
    val message: String = "Not connected",
    val driverActiveOnHost: Boolean = false
)

class NexusWebSocketClient(
    private val scope: CoroutineScope,
    private val onConnectedHaptic: () -> Unit,
    private val onDisconnectedHaptic: () -> Unit
) {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(5, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val seq = AtomicLong(1)
    private var lastSendMs = 0L
    private var lastSentButtons = -1

    private var ws: WebSocket? = null
    private var sessionToken: String? = null
    private var lastTarget: PairingTarget? = null
    private var autoReconnectEnabled: Boolean = true
    private var reconnectJob: Job? = null
    private var heartbeatJob: Job? = null

    private val _telemetry = MutableStateFlow(ConnectionTelemetry())
    val telemetry: StateFlow<ConnectionTelemetry> = _telemetry

    fun connect(target: PairingTarget, batteryPercent: Int, isCharging: Boolean, autoReconnect: Boolean = true) {
        if (!PairingTarget.isPrivateLanIp(target.ip)) {
            _telemetry.value = ConnectionTelemetry(ConnectionStatus.ERROR, message = "Refused non-LAN IP: ${target.ip}")
            return
        }
        lastTarget = target
        autoReconnectEnabled = autoReconnect
        reconnectJob?.cancel()
        disconnectInternal(sendPacket = false)

        _telemetry.value = ConnectionTelemetry(ConnectionStatus.CONNECTING, message = "Connecting to ${target.ip}:${target.port}...")
        val req = Request.Builder().url("ws://${target.ip}:${target.port}/nexus/").build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _telemetry.value = ConnectionTelemetry(ConnectionStatus.PAIRING, message = "Authenticating PIN...")
                val pairReq = buildJsonObject {
                    put("v", 1); put("type", "pair_req"); put("seq", seq.getAndIncrement())
                    put("ts", System.currentTimeMillis())
                    putJsonObject("payload") {
                        put("pin", target.pin)
                        put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}")
                        put("androidVersion", "Android ${Build.VERSION.RELEASE}")
                        put("batteryPercent", batteryPercent)
                        put("isCharging", isCharging)
                    }
                }
                webSocket.send(pairReq.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) = handleServerMessage(text)

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                sessionToken = null
                onDisconnectedHaptic()
                _telemetry.value = ConnectionTelemetry(ConnectionStatus.ERROR, message = t.message ?: "Connection lost")
                scheduleReconnect(batteryPercent, isCharging)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                sessionToken = null
                onDisconnectedHaptic()
                _telemetry.value = ConnectionTelemetry(ConnectionStatus.DISCONNECTED, message = "Disconnected")
            }
        })
    }

    private fun handleServerMessage(text: String) {
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        when (obj["type"]?.jsonPrimitive?.contentOrNull) {
            "pair_ack" -> {
                sessionToken = obj["sessionToken"]?.jsonPrimitive?.contentOrNull
                val driverActive = obj["payload"]?.jsonObject?.get("driverActive")?.jsonPrimitive?.booleanOrNull ?: false
                _telemetry.value = ConnectionTelemetry(
                    ConnectionStatus.CONNECTED,
                    message = if (driverActive) "Connected (Xbox 360 Virtual Driver)" else "Connected (Host Diagnostic Mode)",
                    driverActiveOnHost = driverActive
                )
                onConnectedHaptic()
                startHeartbeat()
            }
            "heartbeat_ack" -> {
                val sentTs = obj["ts"]?.jsonPrimitive?.longOrNull ?: return
                val rtt = (System.currentTimeMillis() - sentTs).coerceAtLeast(0)
                _telemetry.value = _telemetry.value.copy(latencyMs = rtt / 2.0)
            }
            "error" -> {
                val msg = obj["payload"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull ?: "Pairing rejected"
                _telemetry.value = ConnectionTelemetry(ConnectionStatus.ERROR, message = msg)
            }
        }
    }

    fun sendGamepadState(state: GamepadState) {
        val token = sessionToken ?: return
        val socket = ws ?: return
        val now = System.currentTimeMillis()
        // Zero-lag buttons; cap analog-only touch-move packets to ~70Hz to prevent Wi-Fi queue bloat
        if (state.buttons == lastSentButtons && (now - lastSendMs) < 14L) return
        lastSendMs = now
        lastSentButtons = state.buttons

        val packet = buildJsonObject {
            put("v", 1); put("type", "input_state"); put("seq", seq.getAndIncrement())
            put("ts", now); put("sessionToken", token)
            putJsonObject("payload") {
                put("buttons", state.buttons)
                put("lx", state.lx.coerceIn(-1f, 1f))
                put("ly", state.ly.coerceIn(-1f, 1f))
                put("rx", state.rx.coerceIn(-1f, 1f))
                put("ry", state.ry.coerceIn(-1f, 1f))
                put("lt", state.lt.coerceIn(0f, 1f))
                put("rt", state.rt.coerceIn(0f, 1f))
            }
        }
        socket.send(packet.toString())
    }

    fun sendNeutralAndDisconnect() {
        lastSentButtons = -1
        sendGamepadState(GamepadState.NEUTRAL)
        disconnectInternal(sendPacket = true)
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive && sessionToken != null) {
                val hb = buildJsonObject {
                    put("v", 1); put("type", "heartbeat"); put("seq", seq.getAndIncrement())
                    put("ts", System.currentTimeMillis()); put("sessionToken", sessionToken)
                    putJsonObject("payload") {}
                }
                ws?.send(hb.toString())
                delay(200)
            }
        }
    }

    private fun scheduleReconnect(battery: Int, charging: Boolean) {
        val t = lastTarget ?: return
        if (!autoReconnectEnabled) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            _telemetry.value = _telemetry.value.copy(status = ConnectionStatus.RECONNECTING, message = "Reconnecting to ${t.ip}...")
            delay(2000)
            connect(t, battery, charging, autoReconnect = true)
        }
    }

    private fun disconnectInternal(sendPacket: Boolean) {
        heartbeatJob?.cancel()
        if (sendPacket && sessionToken != null) {
            val bye = buildJsonObject {
                put("v", 1); put("type", "disconnect"); put("seq", seq.getAndIncrement())
                put("ts", System.currentTimeMillis()); put("sessionToken", sessionToken)
                putJsonObject("payload") {}
            }
            ws?.send(bye.toString())
        }
        ws?.close(1000, "Client closed")
        ws = null
        sessionToken = null
    }
}
