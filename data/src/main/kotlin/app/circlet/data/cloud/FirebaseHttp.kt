package app.circlet.data.cloud

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI

internal object FirebaseHttp : CloudHttp {
    override fun request(url: String, method: String, body: String?): CloudHttpResponse = request(url, method, body, emptyMap())

    fun request(url: String, method: String, body: String?, headers: Map<String, String>): CloudHttpResponse {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            headers.forEach(connection::setRequestProperty)
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type",
                    if (URI(url).host == "securetoken.googleapis.com") {
                        "application/x-www-form-urlencoded"
                    } else {
                        "application/json; charset=UTF-8"
                    },
                )
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val input = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = input?.use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    if (output.size() + read > 8_000_000) throw CloudFailure("Cloud response is too large. Try again after updating Circlet.")
                    output.write(buffer, 0, read)
                }
                output.toString(Charsets.UTF_8.name())
            }.orEmpty()
            return CloudHttpResponse(status, response)
        } finally {
            connection.disconnect()
        }
    }
}
