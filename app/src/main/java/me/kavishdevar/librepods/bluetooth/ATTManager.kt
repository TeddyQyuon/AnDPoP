/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.bluetooth

import android.bluetooth.BluetoothSocket
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private const val TAG = "ATTManager"

enum class ATTHandles(val value: Int) {
    TRANSPARENCY(0x18),
    LOUD_SOUND_REDUCTION(0x1B),
    HEARING_AID(0x2A)
}

enum class ATTCCCDHandles(val value: Int) {
    TRANSPARENCY(ATTHandles.TRANSPARENCY.value + 1),
    //    LOUD_SOUND_REDUCTION(ATTHandles.LOUD_SOUND_REDUCTION.value + 1), // doesn't work
    HEARING_AID(ATTHandles.HEARING_AID.value + 1)
}

// ATT read and write responses do not identify the characteristic. Keep one request
// in flight on each socket and never carry queued replies across reconnects.
internal class AttRequests(private val send: (ByteArray) -> Unit) {
    private class Pending(val request: Byte, val response: Byte) {
        val result = LinkedBlockingQueue<ByteArray>(1)
    }

    @Volatile private var pending: Pending? = null
    @Volatile private var closed = false

    @Synchronized
    fun exchange(packet: ByteArray, response: Byte, timeoutMillis: Long): ByteArray? {
        val next = Pending(packet.first(), response)
        pending = next
        return try {
            if (closed) return null
            send(packet)
            val reply = next.result.poll(timeoutMillis, TimeUnit.MILLISECONDS)
            // A late acknowledgement would be indistinguishable from the next one.
            if (reply == null) close()
            reply?.takeIf { !closed && it.firstOrNull() == response }
        } catch (e: Exception) {
            close()
            Log.w(TAG, "ATT request interrupted or failed", e)
            null
        } finally {
            pending = null
        }
    }

    fun receive(packet: ByteArray) {
        val active = pending ?: return
        val opcode = packet.firstOrNull() ?: return
        if (opcode == active.response || (opcode == 0x01.toByte() && packet.getOrNull(1) == active.request)) {
            active.result.offer(packet)
        }
    }

    fun close() {
        closed = true
        pending?.result?.offer(byteArrayOf())
    }
}

class ATTManagerv2 {
    private class Session(val socket: BluetoothSocket) {
        val requests = AttRequests { packet ->
            val output = socket.outputStream
            output.write(packet)
            output.flush()
        }
        val values = ConcurrentHashMap<ATTHandles, ByteArray>()
    }

    @Volatile private var session: Session? = null
    @Volatile private var onNotificationReceived: ((handle: Byte, value: ByteArray) -> Unit)? = null

    @Synchronized
    fun startReader() {
        val socket = BluetoothConnectionManager.attSocket ?: return
        if (session?.socket === socket) return
        stopReader()
        val active = Session(socket)
        session = active
        Thread({
            try {
                runReaderLoop(active)
            } catch (e: Exception) {
                if (session === active) Log.w(TAG, "ATT read failed", e)
            } finally {
                active.requests.close()
            }
        }, "ATT-Reader").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun stopReader() {
        val active = session ?: return
        session = null
        active.requests.close()
        runCatching { active.socket.close() }.onFailure { Log.w(TAG, "Error closing ATT", it) }
    }

    fun setOnNotificationReceived(listener: ((handle: Byte, value: ByteArray) -> Unit)?) {
        onNotificationReceived = listener
    }

    fun enableNotification(handle: ATTCCCDHandles, expectedSocket: BluetoothSocket? = BluetoothConnectionManager.attSocket) {
        val active = session?.takeIf { it.socket === expectedSocket } ?: return
        write(active, handle.value.toByte(), byteArrayOf(0x01), 2000)
    }

    fun getCharacteristic(handle: ATTHandles, expectedSocket: BluetoothSocket? = BluetoothConnectionManager.attSocket): ByteArray? {
        val active = session?.takeIf { it.socket === expectedSocket } ?: return null
        return active.values[handle] ?: readCharacteristic(handle, expectedSocket = expectedSocket)
    }

    fun readCharacteristic(
        handle: ATTHandles, timeoutMillis: Long = 2000,
        expectedSocket: BluetoothSocket? = BluetoothConnectionManager.attSocket,
    ): ByteArray? {
        val active = session?.takeIf { it.socket === expectedSocket } ?: return null
        val request = byteArrayOf(0x0A, handle.value.toByte(), 0x00)
        val reply = active.requests.exchange(request, 0x0B, timeoutMillis) ?: return null
        if (session !== active || reply.size < 2) return null
        return reply.copyOfRange(1, reply.size).also { active.values[handle] = it }
    }

    fun writeCharacteristic(
        handle: ATTHandles, data: ByteArray, timeoutMillis: Long = 2000,
        expectedSocket: BluetoothSocket? = BluetoothConnectionManager.attSocket,
    ): Boolean {
        val active = session?.takeIf { it.socket === expectedSocket } ?: return false
        if (!write(active, handle.value.toByte(), data, timeoutMillis)) return false
        active.values[handle] = data.copyOf()
        return true
    }

    fun writeCharacteristic(handle: Byte, data: ByteArray, timeoutMillis: Long = 2000): Boolean =
        session?.let { write(it, handle, data, timeoutMillis) } ?: false

    private fun write(active: Session, handle: Byte, data: ByteArray, timeoutMillis: Long): Boolean {
        val request = byteArrayOf(0x12, handle, 0x00) + data
        val reply = active.requests.exchange(request, 0x13, timeoutMillis)
        return session === active && reply?.size == 1
    }

    fun disconnected() = stopReader()

    private fun runReaderLoop(active: Session) {
        val input = active.socket.inputStream
        val buffer = ByteArray(512)
        while (session === active) {
            val len = input.read(buffer)
            if (len < 0 || session !== active) break
            if (len == 0) continue
            val data = buffer.copyOf(len)
            if (data[0] == 0x1B.toByte()) {
                if (len < 4) continue
                val handle = data[1]
                val value = data.copyOfRange(3, len)
                ATTHandles.entries.firstOrNull { it.value.toByte() == handle }?.let {
                    active.values[it] = value
                }
                if (session === active) onNotificationReceived?.invoke(handle, value)
            } else {
                active.requests.receive(data)
            }
        }
    }
}
