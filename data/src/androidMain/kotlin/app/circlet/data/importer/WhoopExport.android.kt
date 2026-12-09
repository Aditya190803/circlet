package app.circlet.data.importer

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

internal actual fun readZipEntryUtf8(bytes: ByteArray, fileNameIgnoreCase: String): String? {
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: return null
            if (!entry.isDirectory && entry.name.substringAfterLast('/').equals(fileNameIgnoreCase, ignoreCase = true)) {
                return zip.readBytes().toString(Charsets.UTF_8)
            }
        }
    }
}
