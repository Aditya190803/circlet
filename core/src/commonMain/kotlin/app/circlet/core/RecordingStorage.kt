package app.circlet.core

interface RecordingStorage {
    val root: String
    fun read(path: String): ByteArray?
    fun write(path: String, bytes: ByteArray)
    fun append(path: String, bytes: ByteArray) = write(path, (read(path) ?: byteArrayOf()) + bytes)
    fun delete(path: String): Boolean
    fun paths(): List<String>
}
