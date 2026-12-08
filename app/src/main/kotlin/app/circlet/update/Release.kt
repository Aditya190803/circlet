package app.circlet.update

import org.json.JSONObject

/** One published Circlet build, as GitHub's latest-release endpoint describes it. */
data class Release(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkBytes: Long,
    /** Lower-case hex SHA-256 of the APK when GitHub reports one. */
    val sha256: String?,
)

object Releases {
    const val REPOSITORY = "Aditya190803/circlet"
    const val LATEST = "https://api.github.com/repos/$REPOSITORY/releases/latest"

    /** The release in [json], or null when it is a draft, a pre-release or carries no APK. */
    fun parse(json: String): Release? {
        val root = JSONObject(json)
        if (root.optBoolean("draft") || root.optBoolean("prerelease")) return null
        val version = root.optString("tag_name").removePrefix("v").takeIf { versionParts(it) != null } ?: return null
        val assets = root.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map(assets::getJSONObject).firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        val url = apk.optString("browser_download_url").takeIf { it.startsWith("https://") } ?: return null
        val digest = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()
        return Release(version, plainNotes(root.optString("body")), url, apk.optLong("size"), digest)
    }

    /** True when [candidate] is a later version than [installed]. Build suffixes such as `-dev` are ignored. */
    fun isNewer(candidate: String, installed: String): Boolean {
        val a = versionParts(candidate) ?: return false
        val b = versionParts(installed) ?: return true
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun versionParts(version: String): List<Int>? =
        version.substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.isNotEmpty() }

    /** Release notes are Markdown; the app shows them as plain lines. */
    internal fun plainNotes(markdown: String): String =
        markdown.lines()
            .map { it.trim().trimStart('#').trim().replace("**", "").replace("`", "") }
            .map { if (it.startsWith("- ") || it.startsWith("* ")) "• " + it.drop(2) else it }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
}
