package app.circlet.core

import java.net.URI
import java.net.URISyntaxException

internal actual fun urlParts(text: String): UrlParts? {
    val uri = try { URI(text) } catch (_: URISyntaxException) { return null }
    return UrlParts(uri.scheme, uri.port, uri.userInfo, uri.query, uri.fragment, uri.path, uri.host)
}
