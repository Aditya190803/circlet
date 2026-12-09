package app.circlet.ui.strap

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString

/**
 * iOS asks for Bluetooth itself when the strap link starts, and has no notification or battery
 * setting the link depends on, so only nearby access can be missing. Its fix is the app's settings page.
 */
@Composable
actual fun rememberAccess(): Access {
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    return remember(refresh) {
        Access(
            nearby = CBManager.authorization == CBManagerAuthorizationAllowedAlways,
            notifications = true,
            battery = true,
            requestNearby = ::openAppSettings,
            requestNotifications = {},
            requestBattery = {},
        )
    }
}

private fun openAppSettings() {
    NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let {
        UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any?>(), null)
    }
}
