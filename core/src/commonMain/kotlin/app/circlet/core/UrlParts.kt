package app.circlet.core

/** The parts of a URL that [CloudConfig.validated] checks, as `java.net.URI` reports them. */
internal class UrlParts(
    val scheme: String?,
    /** -1 when the URL names no port. */
    val port: Int,
    val userInfo: String?,
    val query: String?,
    val fragment: String?,
    val path: String?,
    val host: String?,
)

/** Null when [text] is not a valid URI. */
internal expect fun urlParts(text: String): UrlParts?
