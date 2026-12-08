package app.circlet.core

import platform.Foundation.NSURLComponents

internal actual fun urlParts(text: String): UrlParts? {
    val url = NSURLComponents.componentsWithString(text) ?: return null
    return UrlParts(
        scheme = url.scheme,
        port = url.port?.intValue ?: -1,
        userInfo = listOfNotNull(url.user, url.password).takeIf { it.isNotEmpty() }?.joinToString(":"),
        query = url.query,
        fragment = url.fragment,
        path = url.path,
        host = url.host,
    )
}
