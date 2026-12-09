package app.circlet.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** NOTICE.md as packaged into the app's assets. Null while reading, [Result.failure] if absent. */
@Composable
actual fun rememberNotice(): Result<String>? {
    val context = LocalContext.current
    val notice by produceState<Result<String>?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.assets.open("NOTICE.md").bufferedReader().use { it.readText() } }
        }
    }
    return notice
}
