package io.github.mcfreeman92.tvremote.protocol

import io.github.mcfreeman92.tvremote.protocol.proto.Options
import io.github.mcfreeman92.tvremote.protocol.proto.OuterMessage
import io.github.mcfreeman92.tvremote.protocol.proto.PairingRequest
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteDirection
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteEditInfo
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteImeBatchEdit
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteImeObject
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteKeyInject
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteMessage
import io.github.mcfreeman92.tvremote.protocol.proto.RemotePingRequest
import io.github.mcfreeman92.tvremote.protocol.proto.RemotePingResponse
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteStart
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The expected bytes below were worked out by hand from the field numbers in the .proto files. */
class WireFormatTest {
    private fun delimited(message: com.google.protobuf.MessageLite) =
        ByteArrayOutputStream().also { message.writeDelimitedTo(it) }.toByteArray()

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun keyPressIsEncodedAsTheTvExpects() {
        // remote_key_inject = field 10 (tag 0x52), key_code = field 1 (19), direction = field 2 (SHORT = 3)
        val press = RemoteMessage.newBuilder()
            .setRemoteKeyInject(RemoteKeyInject.newBuilder().setKeyCodeValue(19).setDirection(RemoteDirection.SHORT))
            .build()
        assertArrayEquals(bytes(0x06, 0x52, 0x04, 0x08, 0x13, 0x10, 0x03), delimited(press))
    }

    @Test
    fun insertedTextIsEncodedAsTheTvExpects() {
        // remote_ime_batch_edit = field 21 (tag 0xAA 0x01) { ime_counter 5, field_counter 9,
        //   edit_info[ { insert 1, text_field_status { start 2, end 2, value "hi" } } ] }
        val edit = RemoteMessage.newBuilder().setRemoteImeBatchEdit(
            RemoteImeBatchEdit.newBuilder().setImeCounter(5).setFieldCounter(9).addEditInfo(
                RemoteEditInfo.newBuilder().setInsert(1)
                    .setTextFieldStatus(RemoteImeObject.newBuilder().setStart(2).setEnd(2).setValue("hi")),
            ),
        ).build()
        assertArrayEquals(
            bytes(0x15, 0xAA, 0x01, 0x12, 0x08, 0x05, 0x10, 0x09, 0x1A, 0x0C, 0x08, 0x01, 0x12, 0x08, 0x08, 0x02, 0x10, 0x02, 0x1A, 0x02, 0x68, 0x69),
            delimited(edit),
        )
    }

    @Test
    fun pingResponseEchoesTheValue() {
        // remote_ping_response = field 9 (tag 0x4A), val1 = field 1
        val pong = RemoteMessage.newBuilder().setRemotePingResponse(RemotePingResponse.newBuilder().setVal1(7)).build()
        assertArrayEquals(bytes(0x04, 0x4A, 0x02, 0x08, 0x07), delimited(pong))
    }

    @Test
    fun pingRequestFromTheTvIsDecoded() {
        // remote_ping_request = field 8 (tag 0x42) { val1 = 300 (varint AC 02), val2 = 1 }
        val wire = bytes(0x08, 0x42, 0x06, 0x08, 0xAC, 0x02, 0x10, 0x01)
        val message = RemoteMessage.parseDelimitedFrom(ByteArrayInputStream(wire))!!
        assertTrue(message.hasRemotePingRequest())
        assertEquals(RemotePingRequest.newBuilder().setVal1(300).setVal2(1).build(), message.remotePingRequest)
    }

    @Test
    fun remoteStartIsDecoded() {
        // remote_start = field 40 (tag 0xC2 0x02) { started = true }
        val wire = bytes(0x05, 0xC2, 0x02, 0x02, 0x08, 0x01)
        val message = RemoteMessage.parseDelimitedFrom(ByteArrayInputStream(wire))!!
        assertEquals(RemoteStart.newBuilder().setStarted(true).build(), message.remoteStart)
    }

    @Test
    fun unknownFieldsFromTheTvAreSkipped() {
        // remote_set_volume_level (field 50) is not in our .proto: it must be ignored, not break the parse.
        val wire = bytes(0x07, 0x92, 0x03, 0x02, 0x08, 0x05, 0x4A, 0x00)
        val message = RemoteMessage.parseDelimitedFrom(ByteArrayInputStream(wire))!!
        assertTrue(message.hasRemotePingResponse())
    }

    @Test
    fun pairingRequestIsEncodedAsTheTvExpects() {
        // protocol_version = 2, status = 200 (C8 01), pairing_request = field 10 (tag 0x52) { service_name "atvremote", client_name "tv" }
        val request = OuterMessage.newBuilder()
            .setProtocolVersion(2)
            .setStatus(OuterMessage.Status.STATUS_OK)
            .setPairingRequest(PairingRequest.newBuilder().setServiceName("atvremote").setClientName("tv"))
            .build()
        val expected = bytes(0x08, 0x02, 0x10, 0xC8, 0x01, 0x52, 0x0F, 0x0A, 0x09) +
            "atvremote".toByteArray() + bytes(0x12, 0x02) + "tv".toByteArray()
        assertArrayEquals(byteArrayOf(expected.size.toByte()) + expected, delimited(request))
    }

    @Test
    fun hexadecimalSixSymbolOptionsRoundTrip() {
        val encoding = Options.Encoding.newBuilder()
            .setType(Options.Encoding.EncodingType.ENCODING_TYPE_HEXADECIMAL)
            .setSymbolLength(6)
            .build()
        val message = OuterMessage.newBuilder()
            .setProtocolVersion(2)
            .setStatus(OuterMessage.Status.STATUS_OK)
            .setOptions(Options.newBuilder().setPreferredRole(Options.RoleType.ROLE_TYPE_INPUT).addInputEncodings(encoding))
            .build()
        val decoded = OuterMessage.parseDelimitedFrom(ByteArrayInputStream(delimited(message)))!!
        assertEquals(message, decoded)
        assertEquals(6, decoded.options.getInputEncodings(0).symbolLength)
    }

    @Test
    fun severalMessagesInOneStreamAreSplitCorrectly() {
        val stream = ByteArrayOutputStream()
        repeat(3) { i -> RemoteMessage.newBuilder().setRemotePingResponse(RemotePingResponse.newBuilder().setVal1(i + 1)).build().writeDelimitedTo(stream) }
        val input = ByteArrayInputStream(stream.toByteArray())
        val values = generateSequence { RemoteMessage.parseDelimitedFrom(input) }.map { it.remotePingResponse.val1 }.toList()
        assertEquals(listOf(1, 2, 3), values)
    }
}
