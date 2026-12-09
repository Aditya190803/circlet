package app.circlet.ioskit

import app.circlet.ui.CircletRoot
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/**
 * Opens storage and the strap link. The app calls this as it launches, including when iOS relaunches
 * it in the background to restore a Bluetooth connection, so CoreBluetooth finds its central again.
 */
fun startCirclet() {
    IosBackend.start()
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    CircletRoot(IosHost)
}
