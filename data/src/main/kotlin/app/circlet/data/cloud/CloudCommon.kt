package app.circlet.data.cloud

internal class CloudFailure(message: String) : Exception(message)

internal data class CloudHttpResponse(val status: Int, val body: String)

internal fun interface CloudHttp {
    fun request(url: String, method: String, body: String?): CloudHttpResponse
}

internal data class CloudRow(val table: String, val key: String, val payload: String?)

internal fun cloudKey(text: String): String {
    val digits = "0123456789abcdef"
    val bytes = text.encodeToByteArray()
    return buildString(bytes.size * 2) {
        for (byte in bytes) {
            val value = byte.toInt() and 255
            append(digits[value ushr 4])
            append(digits[value and 15])
        }
    }
}

internal interface CloudRemote {
    fun format(): Int?
    fun read(table: String, accept: (CloudRow) -> Unit)
    fun readRange(table: String, fromKey: String, toKey: String, accept: (CloudRow) -> Unit) =
        read(table) { if (it.key >= fromKey && it.key <= toKey) accept(it) }
    fun upload(rows: List<CloudRow>)
}

/** Matches `java.net.URLEncoder.encode(value, "UTF-8")` across platforms. */
internal fun urlEncode(value: String): String {
    val hex = "0123456789ABCDEF"
    val bytes = value.encodeToByteArray()
    return buildString(bytes.size) {
        for (byte in bytes) {
            val c = byte.toInt() and 0xFF
            when {
                c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
                    c == '-'.code || c == '_'.code || c == '.'.code || c == '*'.code -> append(c.toChar())
                c == ' '.code -> append('+')
                else -> {
                    append('%')
                    append(hex[c ushr 4])
                    append(hex[c and 0x0F])
                }
            }
        }
    }
}
