package app.circlet.ui

import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun systemUses24HourClock(): Boolean = DateFormat.is24HourFormat(LocalContext.current)

@Composable
actual fun rememberOpenBluetoothSettings(): () -> Unit {
    val context = LocalContext.current
    return { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
}

@Composable
actual fun rememberAppVersion(): String {
    val context = LocalContext.current
    return remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }
}
