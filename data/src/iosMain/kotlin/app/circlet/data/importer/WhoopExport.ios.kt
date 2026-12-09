package app.circlet.data.importer

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream

/**
 * Reads a named entry from a ZIP archive using central directory metadata (STORE or DEFLATE).
 * Offsets and sizes are unsigned 32-bit and checked against the archive, so a damaged one reads as null.
 */
internal actual fun readZipEntryUtf8(bytes: ByteArray, fileNameIgnoreCase: String): String? {
    fun fits(start: Long, length: Long) = start >= 0 && length >= 0 && start + length <= bytes.size
    val eocd = findEocd(bytes) ?: return null
    val entryCount = u16(bytes, eocd + 10)
    var pos = u32(bytes, eocd + 16)
    repeat(entryCount) {
        if (!fits(pos, 46) || u32(bytes, pos.toInt()) != 0x02014B50L) return null
        val at = pos.toInt()
        val method = u16(bytes, at + 10)
        val compressedSize = u32(bytes, at + 20)
        val uncompressedSize = u32(bytes, at + 24)
        val nameLen = u16(bytes, at + 28)
        val extraLen = u16(bytes, at + 30)
        val commentLen = u16(bytes, at + 32)
        val localOffset = u32(bytes, at + 42)
        if (!fits(pos + 46, nameLen.toLong())) return null
        val name = bytes.decodeToString(at + 46, at + 46 + nameLen)
        pos += 46L + nameLen + extraLen + commentLen
        if (!name.endsWith("/") && name.substringAfterLast('/').equals(fileNameIgnoreCase, ignoreCase = true)) {
            if (!fits(localOffset, 30) || u32(bytes, localOffset.toInt()) != 0x04034B50L) return null
            val localNameLen = u16(bytes, localOffset.toInt() + 26)
            val localExtraLen = u16(bytes, localOffset.toInt() + 28)
            val dataStart = localOffset + 30 + localNameLen + localExtraLen
            if (!fits(dataStart, compressedSize)) return null
            val start = dataStart.toInt()
            val length = compressedSize.toInt()
            val payload = when (method) {
                0 -> bytes.copyOfRange(start, start + length)
                8 -> inflateRaw(bytes, start, length, minOf(uncompressedSize, MAX_INITIAL_BUFFER).toInt()) ?: return null
                else -> return null
            }
            return payload.decodeToString()
        }
    }
    return null
}

// A damaged header can claim gigabytes; the inflate buffer starts small and grows to the real size.
private const val MAX_INITIAL_BUFFER = 1L shl 20

private fun findEocd(bytes: ByteArray): Int? {
    val minPos = maxOf(0, bytes.size - 65_557)
    for (i in bytes.size - 22 downTo minPos) {
        if (u32(bytes, i) == 0x06054B50L) return i
    }
    return null
}

private fun u16(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

private fun u32(bytes: ByteArray, offset: Int): Long =
    (bytes[offset].toLong() and 0xFF) or
        ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
        ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
        ((bytes[offset + 3].toLong() and 0xFF) shl 24)

@OptIn(ExperimentalForeignApi::class)
private fun inflateRaw(input: ByteArray, offset: Int, length: Int, expectedSize: Int): ByteArray? = memScoped {
    val stream = alloc<z_stream>()
    if (inflateInit2(stream.ptr, -15) != Z_OK) return@memScoped null
    try {
        var buf = ByteArray(maxOf(expectedSize, 1))
        var produced = 0
        var result: ByteArray? = null
        input.usePinned { src ->
            stream.next_in = src.addressOf(offset).reinterpret()
            stream.avail_in = length.toUInt()
            while (true) {
                if (produced == buf.size) buf = buf.copyOf(buf.size * 2)
                val status = buf.usePinned { dst ->
                    stream.next_out = dst.addressOf(produced).reinterpret()
                    stream.avail_out = (buf.size - produced).toUInt()
                    val code = inflate(stream.ptr, Z_NO_FLUSH)
                    produced = buf.size - stream.avail_out.toInt()
                    code
                }
                if (status == Z_STREAM_END) {
                    result = buf.copyOf(produced)
                    break
                }
                if (status != Z_OK) break
            }
        }
        result
    } finally {
        inflateEnd(stream.ptr)
    }
}
