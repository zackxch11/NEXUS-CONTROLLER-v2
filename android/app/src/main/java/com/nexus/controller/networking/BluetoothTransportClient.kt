package com.nexus.controller.networking

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import com.nexus.controller.controller.GamepadState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

data class PairedBtDevice(val name: String, val address: String)

/**
 * Local Bluetooth Classic (RFCOMM SPP) transport carrying the exact same NEXUS v1 JSON
 * wire protocol as Wi-Fi WebSockets—works even when no Wi-Fi router is available.
 */
class BluetoothTransportClient(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val seq = AtomicLong(1)
    private var socket: BluetoothSocket? = null
    private var outStream: OutputStream? = null
    private var connectJob: Job? = null

    private val _status = MutableStateFlow("Bluetooth Idle")
    val status: StateFlow<String> = _status

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    private fun adapter(): BluetoothAdapter? {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<PairedBtDevice> {
        val bt = adapter() ?: return emptyList()
        return runCatching {
            bt.bondedDevices?.map { PairedBtDevice(it.name ?: "Unnamed PC", it.address) } ?: emptyList()
        }.getOrElse { emptyList() }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        disconnect()
        connectJob = scope.launch(Dispatchers.IO) {
            _status.value = "Connecting via Bluetooth..."
            runCatching {
                val bt = adapter() ?: error("Bluetooth unavailable on device")
                val dev: BluetoothDevice = bt.getRemoteDevice(address)
                val sock = dev.createRfcommSocketToServiceRecord(sppUuid)
                bt.cancelDiscovery()
                sock.connect()
                socket = sock
                outStream = sock.outputStream
                _connected.value = true
                _status.value = "Bluetooth Connected (${dev.name ?: address})"

                val hello = buildJsonObject {
                    put("v", 1); put("type", "pair_req"); put("seq", seq.getAndIncrement())
                    put("ts", System.currentTimeMillis())
                    putJsonObject("payload") {
                        put("pin", "BT_SPP")
                        put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}")
                        put("androidVersion", "Android ${Build.VERSION.RELEASE}")
                    }
                }
                writeLine(hello.toString())
            }.onFailure { err ->
                _connected.value = false
                _status.value = "Bluetooth Error: ${err.message ?: "Check PC Bluetooth COM port & pairing"}"
                disconnect()
            }
        }
    }

    fun sendGamepadState(state: GamepadState) {
        if (!_connected.value) return
        val pkt = buildJsonObject {
            put("v", 1); put("type", "input_state"); put("seq", seq.getAndIncrement())
            put("ts", System.currentTimeMillis())
            put("sessionToken", "bt_spp_session")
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
        scope.launch(Dispatchers.IO) { writeLine(pkt.toString()) }
    }

    private fun writeLine(line: String) {
        runCatching {
            outStream?.write((line + "\n").toByteArray(Charsets.UTF_8))
            outStream?.flush()
        }.onFailure {
            _connected.value = false
            _status.value = "Bluetooth Disconnected"
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        runCatching { outStream?.close() }
        runCatching { socket?.close() }
        outStream = null
        socket = null
        _connected.value = false
        _status.value = "Bluetooth Disconnected"
    }
}
