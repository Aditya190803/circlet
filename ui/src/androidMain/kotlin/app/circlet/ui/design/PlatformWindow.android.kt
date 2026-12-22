package app.circlet.ui.design

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import java.io.File
import androidx.core.view.WindowCompat
import androidx.core.content.FileProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import android.graphics.Bitmap
import android.content.Intent
import android.content.ClipData
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

@Composable
actual fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
actual fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val bars = WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = dark
        bars.isAppearanceLightNavigationBars = dark
    }
}

@Composable
actual fun rememberImageSharer(): (ImageBitmap, String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return { image, name ->
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                val file = File(context.cacheDir, "shared/$name").apply { parentFile?.mkdirs() }
                file.outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
                FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            }
            val send = Intent(Intent.ACTION_SEND)
                .setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(name, uri)
            context.startActivity(Intent.createChooser(send, null))
        }
    }
}

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)
