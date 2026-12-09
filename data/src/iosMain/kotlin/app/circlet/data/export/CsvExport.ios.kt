package app.circlet.data.export

/** Standard PKWARE ZIP archive using STORE (method 0) and IEEE CRC-32. */
internal actual fun zipUtf8Entries(entries: List<Pair<String, String>>): ByteArray {
    val body = ByteBufferBuilder()
    val central = ByteBufferBuilder()
    for ((name, text) in entries) {
        val nameBytes = name.encodeToByteArray()
        val data = text.encodeToByteArray()
        val crc = crc32(data)
        val localOffset = body.size

        // Local file header
        body.putIntLe(0x04034B50)
        body.putShortLe(20) // version needed
        body.putShortLe(0x0800) // UTF-8 filename flag
        body.putShortLe(0) // STORE
        body.putShortLe(0) // mod time
        body.putShortLe(0) // mod date
        body.putIntLe(crc)
        body.putIntLe(data.size)
        body.putIntLe(data.size)
        body.putShortLe(nameBytes.size)
        body.putShortLe(0) // extra length
        body.putBytes(nameBytes)
        body.putBytes(data)

        // Central directory header
        central.putIntLe(0x02014B50)
        central.putShortLe(20) // version made by
        central.putShortLe(20) // version needed
        central.putShortLe(0x0800) // UTF-8 filename flag
        central.putShortLe(0) // STORE
        central.putShortLe(0)
        central.putShortLe(0)
        central.putIntLe(crc)
        central.putIntLe(data.size)
        central.putIntLe(data.size)
        central.putShortLe(nameBytes.size)
        central.putShortLe(0) // extra length
        central.putShortLe(0) // comment length
        central.putShortLe(0) // disk number
        central.putShortLe(0) // internal attrs
        central.putIntLe(0) // external attrs
        central.putIntLe(localOffset)
        central.putBytes(nameBytes)
    }
    val centralOffset = body.size
    val centralBytes = central.toByteArray()
    body.putBytes(centralBytes)

    // End of central directory record
    body.putIntLe(0x06054B50)
    body.putShortLe(0)
    body.putShortLe(0)
    body.putShortLe(entries.size)
    body.putShortLe(entries.size)
    body.putIntLe(centralBytes.size)
    body.putIntLe(centralOffset)
    body.putShortLe(0)
    return body.toByteArray()
}

private fun crc32(data: ByteArray): Int {
    var crc = -1
    for (byte in data) {
        crc = crc xor (byte.toInt() and 0xFF)
        repeat(8) {
            crc = if ((crc and 1) != 0) (crc ushr 1) xor 0xEDB88320.toInt() else crc ushr 1
        }
    }
    return crc.inv()
}

private class ByteBufferBuilder {
    private var buffer = ByteArray(256)
    var size: Int = 0
        private set

    fun putShortLe(value: Int) {
        ensure(2)
        buffer[size++] = (value and 0xFF).toByte()
        buffer[size++] = ((value ushr 8) and 0xFF).toByte()
    }

    fun putIntLe(value: Int) {
        ensure(4)
        buffer[size++] = (value and 0xFF).toByte()
        buffer[size++] = ((value ushr 8) and 0xFF).toByte()
        buffer[size++] = ((value ushr 16) and 0xFF).toByte()
        buffer[size++] = ((value ushr 24) and 0xFF).toByte()
    }

    fun putBytes(bytes: ByteArray) {
        ensure(bytes.size)
        bytes.copyInto(buffer, size)
        size += bytes.size
    }

    fun toByteArray(): ByteArray = buffer.copyOf(size)

    private fun ensure(extra: Int) {
        val needed = size + extra
        if (needed <= buffer.size) return
        var next = buffer.size * 2
        while (next < needed) next *= 2
        buffer = buffer.copyOf(next)
    }
}
