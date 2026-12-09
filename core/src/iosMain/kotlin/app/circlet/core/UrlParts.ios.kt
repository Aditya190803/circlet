package app.circlet.core

import platform.Foundation.NSURLComponents

// java.net.URI only reports a host for a plain hostname or IPv4 address (no percent escapes,
// labels of letters, digits and inner hyphens, last label starting with a letter).
// NSURLComponents.host decodes escapes, so the raw percent-encoded host is checked instead.
private val JAVA_HOSTNAME = Regex("""^(?:[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?\.)*[A-Za-z](?:[A-Za-z0-9-]*[A-Za-z0-9])?\.?$""")
private val IPV4 = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
private val AUTHORITY = Regex("""^[A-Za-z][A-Za-z0-9+.-]*://([^/?#]*)""")

// URI reports no host when the port doesn't fit an Int; NSURLComponents reports no port instead.
private fun portFitsInt(text: String): Boolean {
    val authority = AUTHORITY.find(text)?.groupValues?.get(1) ?: return true
    val port = authority.substringAfterLast('@').substringAfterLast(':', "")
    return port.isEmpty() || port.toIntOrNull() != null
}

internal actual fun urlParts(text: String): UrlParts? {
    val url = NSURLComponents.componentsWithString(text) ?: return null
    val host = url.percentEncodedHost?.takeIf { portFitsInt(text) && (JAVA_HOSTNAME.matches(it) || IPV4.matches(it)) }
    return UrlParts(
        scheme = url.scheme,
        port = url.port?.intValue ?: -1,
        userInfo = listOfNotNull(url.percentEncodedUser, url.percentEncodedPassword).takeIf { it.isNotEmpty() }?.joinToString(":"),
        query = url.percentEncodedQuery,
        fragment = url.percentEncodedFragment,
        path = url.percentEncodedPath,
        host = host,
    )
}
