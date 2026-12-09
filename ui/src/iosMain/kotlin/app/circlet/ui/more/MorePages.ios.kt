package app.circlet.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

/** NOTICE.md is copied into the app bundle by the Xcode project. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberNotice(): Result<String>? = remember {
    runCatching {
        val path = checkNotNull(NSBundle.mainBundle.pathForResource("NOTICE", "md")) { "NOTICE.md is not in the app bundle" }
        checkNotNull(NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)) { "NOTICE.md could not be read" }
    }
}
