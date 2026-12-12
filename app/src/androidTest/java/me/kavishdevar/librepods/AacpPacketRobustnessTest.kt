// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods

import me.kavishdevar.librepods.bluetooth.AACPManager
import me.kavishdevar.librepods.data.AirPodsNotifications
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit probes for packets that arrive from the earbuds.
 *
 * AirPodsService's socket read loop catches every exception from packet handling and treats it
 * as a disconnect. So a parser that throws on a short or unexpected packet drops the whole
 * AirPods connection. Each test feeds truncated or unexpected packets to one parser and lists
 * every packet that made it throw. A passing test means the parser ignores bad input safely.
 */
class AacpPacketRobustnessTest {
    private val header = byteArrayOf(0x04, 0x00, 0x04, 0x00)

    /** A packet with the AACP header, the given opcode, and zero padding up to [length] bytes. */
    private fun packet(opcode: Byte, length: Int): ByteArray =
        ByteArray(length).also { bytes ->
            header.copyInto(bytes, endIndex = minOf(header.size, length))
            if (length > 4) bytes[4] = opcode
        }

    private fun failures(
        opcode: Byte,
        lengths: IntRange,
        parse: (ByteArray) -> Unit,
    ): List<String> = lengths.mapNotNull { length ->
        runCatching { parse(packet(opcode, length)) }.exceptionOrNull()?.let {
            "opcode 0x%02X, %d bytes: %s".format(opcode, length, it::class.java.simpleName)
        }
    }

    private fun assertNone(what: String, failures: List<String>) {
        assertTrue("$what threw on ${failures.size} packet(s):\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun aacpManagerIgnoresShortPacketsForEveryOpcode() {
        val all = (0..255).flatMap { opcode ->
            failures(opcode.toByte(), 6..24) { AACPManager().receivePacket(it) }
        }
        assertNone("AACPManager.receivePacket", all)
    }

    @Test
    fun connectedDevicesPacketShorterThanNineBytes() {
        assertNone(
            "CONNECTED_DEVICES",
            failures(AACPManager.Companion.Opcodes.CONNECTED_DEVICES, 6..12) { AACPManager().receivePacket(it) },
        )
    }

    @Test
    fun smartRoutingPacketShorterThanTwelveBytes() {
        assertNone(
            "SMART_ROUTING_RESP",
            failures(AACPManager.Companion.Opcodes.SMART_ROUTING_RESP, 6..14) { AACPManager().receivePacket(it) },
        )
    }

    @Test
    fun informationPacketWithoutStrings() {
        assertNone(
            "INFORMATION",
            failures(AACPManager.Companion.Opcodes.INFORMATION, 6..16) { AACPManager().receivePacket(it) },
        )
    }

    @Test
    fun conversationAwarenessShortPacket() {
        assertNone(
            "ConversationAwarenessNotification.setData",
            failures(AACPManager.Companion.Opcodes.CONVERSATION_AWARENESS, 6..12) {
                AirPodsNotifications.ConversationAwarenessNotification().setData(it)
            },
        )
    }

    @Test
    fun earDetectionShortPacket() {
        assertNone(
            "EarDetection.setStatus",
            failures(AACPManager.Companion.Opcodes.EAR_DETECTION, 6..10) {
                AirPodsNotifications.EarDetection().setStatus(it)
            },
        )
    }

    @Test
    fun proximityKeysShortPacket() {
        assertNone(
            "parseProximityKeysResponse",
            failures(AACPManager.Companion.Opcodes.PROXIMITY_KEYS_RSP, 5..12) {
                AACPManager().parseProximityKeysResponse(it)
            },
        )
    }

    @Test
    fun stemPressWithUnknownPressType() {
        // A press type that current firmware doesn't send, such as one a future firmware adds.
        val packet = byteArrayOf(0x04, 0x00, 0x04, 0x00, AACPManager.Companion.Opcodes.STEM_PRESS, 0x00, 0x7F, 0x01)
        val failure = runCatching { AACPManager().parseStemPressResponse(packet) }.exceptionOrNull()
        assertTrue(
            "parseStemPressResponse threw ${failure?.javaClass?.simpleName} on an unknown press type; " +
                "AirPodsService.onStemPressReceived doesn't catch it",
            failure == null,
        )
    }

    @Test
    fun batteryPacketShortOrEmpty() {
        // Control case: the battery parser already checks lengths.
        assertNone(
            "BatteryNotification.setBattery",
            failures(AACPManager.Companion.Opcodes.BATTERY_INFO, 0..30) {
                AirPodsNotifications.BatteryNotification().setBattery(it)
            },
        )
    }
}
