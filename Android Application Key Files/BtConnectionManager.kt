package com.smartglove.app


import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

/**
 * Manages Bluetooth Classic RFCOMM connection to HC-05.
 * Named BtConnectionManager to avoid conflict with android.bluetooth.BluetoothManager.
 */
class BtConnectionManager {

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val EXPECTED_VALUES = 8
    }

    private var bluetoothSocket: BluetoothSocket? = null
    private var readJob: Job? = null
    var isConnected: Boolean = false
        private set

    /** Called on MAIN thread when connection status changes. */
    var onStatusChanged: ((status: String, isError: Boolean) -> Unit)? = null

    /** Called on MAIN thread with each valid parsed packet (8 floats). */
    var onDataReceived: ((values: FloatArray) -> Unit)? = null

    /** Called on MAIN thread when a malformed packet is skipped. */
    var onMalformedPacket: ((raw: String) -> Unit)? = null

    @SuppressLint("MissingPermission")
    fun connect(adapter: BluetoothAdapter) {
        if (isConnected) {
            postStatus("Already connected", false)
            return
        }

        val hc05: BluetoothDevice? = adapter.bondedDevices.firstOrNull { device ->
            device.name?.uppercase()?.contains("HC-05") == true ||
                    device.name?.uppercase()?.contains("HC05") == true
        }

        if (hc05 == null) {
            postStatus("HC-05 not found in paired devices!", true)
            return
        }

        postStatus("Connecting to ${hc05.name}...", false)

        readJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                adapter.cancelDiscovery()

                val socket = hc05.createRfcommSocketToServiceRecord(SPP_UUID)
                socket.connect()

                bluetoothSocket = socket
                isConnected = true

                postStatus("Connected to ${hc05.name} ✓", false)

                readLoop(socket)

            } catch (e: Exception) {
                isConnected = false
                postStatus("Connection failed: ${e.message}", true)
            }
        }
    }

    private suspend fun readLoop(socket: BluetoothSocket) {
        val reader = BufferedReader(InputStreamReader(socket.inputStream))

        try {
            while (isConnected) {
                val line = reader.readLine()

                if (line == null) {
                    isConnected = false
                    postStatus("HC-05 disconnected (stream ended)", true)
                    break
                }

                parseLine(line.trim())
            }
        } catch (e: Exception) {
            if (isConnected) {
                isConnected = false
                postStatus("Read error: ${e.message}", true)
            }
        }
    }

    private suspend fun parseLine(line: String) {
        if (line.isEmpty()) return

        val parts = line.split(",")

        if (parts.size != EXPECTED_VALUES) {
            withContext(Dispatchers.Main) {
                onMalformedPacket?.invoke("Bad count (${parts.size}): $line")
            }
            return
        }

        val values = FloatArray(EXPECTED_VALUES)
        for (i in parts.indices) {
            val parsed = parts[i].trim().toFloatOrNull()
            if (parsed == null) {
                withContext(Dispatchers.Main) {
                    onMalformedPacket?.invoke("Bad value at [$i]: $line")
                }
                return
            }
            values[i] = parsed
        }

        withContext(Dispatchers.Main) {
            onDataReceived?.invoke(values)
        }
    }

    fun disconnect() {
        isConnected = false
        readJob?.cancel()
        readJob = null

        try {
            bluetoothSocket?.close()
        } catch (_: Exception) { }
        bluetoothSocket = null

        postStatus("Disconnected", false)
    }

    private fun postStatus(status: String, isError: Boolean) {
        CoroutineScope(Dispatchers.Main).launch {
            onStatusChanged?.invoke(status, isError)
        }
    }
}
