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

/** Reads a named entry from a ZIP archive using central directory metadata (STORE or DEFLATE). */
internal actual fun readZipEntryUtf8(bytes: ByteArray, fileNameIgnoreCase: String): String? {
    val eocd = findEocd(bytes) ?: return null
    val entryCount = u16(bytes, eocd + 10)
    val centralOffset = u32(bytes, eocd + 16)
    var pos = centralOffset
    repeat(entryCount) {
        if (pos + 46 > bytes.size || u32(bytes, pos) != 0x02014B50) return null
        val method = u16(bytes, pos + 10)
        val compressedSize = u32(bytes, pos + 20)
        val uncompressedSize = u32(bytes, pos + 24)
        val nameLen = u16(bytes, pos + 28)
        val extraLen = u16(bytes, pos + 30)
        val commentLen = u16(bytes, pos + 32)
        val localOffset = u32(bytes, pos + 42)
        if (pos + 46 + nameLen > bytes.size) return null
        val name = bytes.decodeToString(pos + 46, pos + 46 + nameLen)
        pos += 46 + nameLen + extraLen + commentLen
        if (!name.endsWith("/") && name.substringAfterLast('/').equals(fileNameIgnoreCase, ignoreCase = true)) {
            if (localOffset + 30 > bytes.size || u32(bytes, localOffset) != 0x04034B50) return null
            val localNameLen = u16(bytes, localOffset + 26)
            val localExtraLen = u16(bytes, localOffset + 28)
            val dataStart = localOffset + 30 + localNameLen + localExtraLen
            val dataEnd = dataStart + compressedSize
            if (dataStart < 0 || dataEnd > bytes.size) return null
            val payload = when (method) {
                0 -> bytes.copyOfRange(dataStart, dataEnd)
                8 -> inflateRaw(bytes, dataStart, compressedSize, uncompressedSize) ?: return null
                else -> return null
            }
            return payload.decodeToString()
        }
    }
    return null
}

private fun findEocd(bytes: ByteArray): Int? {
    val minPos = maxOf(0, bytes.size - 65_557)
    for (i in bytes.size - 22 downTo minPos) {
        if (u32(bytes, i) == 0x06054B50) return i
    }
    return null
}

private fun u16(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

private fun u32(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 3].toInt() and 0xFF) shl 24)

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
