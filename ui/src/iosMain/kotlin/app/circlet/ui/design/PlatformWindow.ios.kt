package app.circlet.ui.design

import platform.UIKit.UIImage
import platform.UIKit.UIActivityViewController
import platform.Foundation.create
import platform.Foundation.NSData
import org.jetbrains.skia.Image
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.BetaInteropApi
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import platform.UIKit.UIApplication

@Composable
actual fun KeepScreenOn(on: Boolean) {
    DisposableEffect(on) {
        UIApplication.sharedApplication.idleTimerDisabled = on
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}

/** The iPhone app follows the system for its bars. */
@Composable
actual fun SystemBarIcons(dark: Boolean) = Unit

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberImageSharer(): (ImageBitmap, String) -> Unit = { image, _ ->
    val bytes = Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData()?.bytes
    if (bytes != null) {
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        val sheet = UIActivityViewController(listOf(UIImage(data = data)), null)
        UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(sheet, true, null)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.compose.ui.backhandler.BackHandler(enabled, onBack)
