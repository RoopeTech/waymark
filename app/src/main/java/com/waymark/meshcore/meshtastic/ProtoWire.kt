package com.waymark.meshcore.meshtastic

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lightweight, zero-codegen Protobuf binary wire reader/writer for Meshtastic messages.
 */
object ProtoWire {
    const val WIRE_VARINT = 0
    const val WIRE_FIXED64 = 1
    const val WIRE_BYTES = 2
    const val WIRE_FIXED32 = 5

    class Writer {
        private val out = ByteArrayOutputStream()

        fun writeVarint(value: Long) {
            var v = value
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.write(v.toInt())
                    return
                }
                out.write(((v.toInt() and 0x7F) or 0x80))
                v = v ushr 7
            }
        }

        fun writeTag(fieldNumber: Int, wireType: Int) {
            writeVarint(((fieldNumber shl 3) or wireType).toLong())
        }

        fun writeUInt32(fieldNumber: Int, value: Long) {
            writeTag(fieldNumber, WIRE_VARINT)
            writeVarint(value and 0xFFFFFFFFL)
        }

        fun writeInt32(fieldNumber: Int, value: Int) {
            writeTag(fieldNumber, WIRE_VARINT)
            writeVarint(value.toLong())
        }

        fun writeBool(fieldNumber: Int, value: Boolean) {
            writeTag(fieldNumber, WIRE_VARINT)
            writeVarint(if (value) 1L else 0L)
        }

        fun writeFixed32(fieldNumber: Int, value: Int) {
            writeTag(fieldNumber, WIRE_FIXED32)
            val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
            out.write(b)
        }

        fun writeFloat(fieldNumber: Int, value: Float) {
            writeFixed32(fieldNumber, java.lang.Float.floatToIntBits(value))
        }

        fun writeBytes(fieldNumber: Int, bytes: ByteArray) {
            writeTag(fieldNumber, WIRE_BYTES)
            writeVarint(bytes.size.toLong())
            out.write(bytes)
        }

        fun writeString(fieldNumber: Int, text: String) {
            writeBytes(fieldNumber, text.toByteArray(Charsets.UTF_8))
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    data class Field(
        val number: Int,
        val wireType: Int,
        val varint: Long = 0L,
        val fixed32: Int = 0,
        val bytes: ByteArray = ByteArray(0)
    ) {
        val asFloat: Float get() = java.lang.Float.intBitsToFloat(fixed32)
        val asString: String get() = bytes.toString(Charsets.UTF_8)
    }

    fun readFields(data: ByteArray): List<Field> {
        val fields = mutableListOf<Field>()
        var pos = 0

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (pos < data.size && shift < 64) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            return result
        }

        while (pos < data.size) {
            val tag = readVarint().toInt()
            val fieldNum = tag ushr 3
            val wireType = tag and 0x07
            if (fieldNum <= 0) break
            when (wireType) {
                WIRE_VARINT -> {
                    val v = readVarint()
                    fields.add(Field(fieldNum, wireType, varint = v))
                }
                WIRE_FIXED64 -> {
                    if (pos + 8 > data.size) break
                    pos += 8
                }
                WIRE_BYTES -> {
                    val len = readVarint().toInt().coerceAtLeast(0)
                    if (pos + len > data.size) break
                    val slice = data.copyOfRange(pos, pos + len)
                    pos += len
                    fields.add(Field(fieldNum, wireType, bytes = slice))
                }
                WIRE_FIXED32 -> {
                    if (pos + 4 > data.size) break
                    val v = ByteBuffer.wrap(data, pos, 4).order(ByteOrder.LITTLE_ENDIAN).getInt()
                    pos += 4
                    fields.add(Field(fieldNum, wireType, fixed32 = v))
                }
                else -> break
            }
        }
        return fields
    }
}
