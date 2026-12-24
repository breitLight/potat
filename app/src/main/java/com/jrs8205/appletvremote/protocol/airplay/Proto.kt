package com.jrs8205.appletvremote.protocol.airplay

import java.io.ByteArrayOutputStream

/** Writes the few protobuf wire types the media remote messages need. */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun int(field: Int, value: Long) = apply { tag(field, 0); varint(out, value) }
    fun int(field: Int, value: Int) = int(field, value.toLong())
    fun bool(field: Int, value: Boolean) = int(field, if (value) 1L else 0L)
    fun double(field: Int, value: Double) = apply { tag(field, 1); littleEndian(value.toRawBits(), 8) }
    fun bytes(field: Int, value: ByteArray) = apply { tag(field, 2); varint(out, value.size.toLong()); out.write(value) }
    fun string(field: Int, value: String) = bytes(field, value.toByteArray())
    fun message(field: Int, build: ProtoWriter.() -> Unit) = bytes(field, ProtoWriter().apply(build).toByteArray())
    fun toByteArray(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wireType: Int) = varint(out, (field.toLong() shl 3) or wireType.toLong())
    private fun littleEndian(bits: Long, size: Int) = repeat(size) { out.write((bits ushr (8 * it)).toInt() and 0xFF) }

    companion object {
        fun varint(out: ByteArrayOutputStream, value: Long) {
            var rest = value
            while (rest and 0x7FL.inv() != 0L) {
                out.write((rest.toInt() and 0x7F) or 0x80)
                rest = rest ushr 7
            }
            out.write(rest.toInt())
        }
    }
}

class ProtoException(message: String) : RuntimeException(message)

/**
 * A decoded protobuf message without a schema: values by field number, and the caller knows the types.
 * Unknown fields are kept and ignored, so new tvOS versions may add what they like.
 */
class ProtoMessage private constructor(private val fields: Map<Int, List<Any>>) {

    fun has(field: Int): Boolean = field in fields
    fun long(field: Int): Long? = fields[field]?.lastOrNull() as? Long
    fun int(field: Int): Int? = long(field)?.toInt()
    fun bool(field: Int): Boolean? = long(field)?.let { it != 0L }
    fun double(field: Int): Double? = (fields[field]?.lastOrNull() as? Fixed64)?.let { Double.fromBits(it.bits) }
    fun float(field: Int): Float? = (fields[field]?.lastOrNull() as? Fixed32)?.let { Float.fromBits(it.bits) }
    fun bytes(field: Int): ByteArray? = fields[field]?.lastOrNull() as? ByteArray
    fun string(field: Int): String? = bytes(field)?.toString(Charsets.UTF_8)
    fun message(field: Int): ProtoMessage? = bytes(field)?.let(::parse)
    fun messages(field: Int): List<ProtoMessage> = fields[field].orEmpty().mapNotNull { (it as? ByteArray)?.let(::parse) }

    /** This message with every field that [update] carries replaced by its value there. */
    fun mergedWith(update: ProtoMessage): ProtoMessage = ProtoMessage(fields + update.fields)

    private data class Fixed32(val bits: Int)
    private data class Fixed64(val bits: Long)

    companion object {
        val EMPTY = ProtoMessage(emptyMap())

        fun parse(data: ByteArray): ProtoMessage {
            val fields = LinkedHashMap<Int, MutableList<Any>>()
            var at = 0
            fun fixed(size: Int): Long {
                if (at + size > data.size) throw ProtoException("message ends inside a value")
                var bits = 0L
                repeat(size) { bits = bits or ((data[at + it].toLong() and 0xFF) shl (8 * it)) }
                at += size
                return bits
            }
            while (at < data.size) {
                val (tag, afterTag) = varint(data, at)
                at = afterTag
                val value: Any = when ((tag and 7).toInt()) {
                    0 -> varint(data, at).let { (value, next) -> at = next; value }
                    1 -> Fixed64(fixed(8))
                    2 -> {
                        val (length, start) = varint(data, at)
                        if (length < 0 || length > data.size - start) throw ProtoException("message ends inside a field")
                        at = start + length.toInt()
                        data.copyOfRange(start, at)
                    }
                    5 -> Fixed32(fixed(4).toInt())
                    else -> throw ProtoException("unsupported wire type ${tag and 7}")
                }
                fields.getOrPut((tag ushr 3).toInt()) { ArrayList(1) } += value
            }
            return ProtoMessage(fields)
        }

        /** The value at [start] and the position after it. */
        fun varint(data: ByteArray, start: Int): Pair<Long, Int> {
            var value = 0L
            var at = start
            var shift = 0
            while (true) {
                if (at >= data.size || shift > 63) throw ProtoException("bad number")
                val byte = data[at++].toInt()
                value = value or ((byte.toLong() and 0x7F) shl shift)
                if (byte and 0x80 == 0) return value to at
                shift += 7
            }
        }
    }
}
