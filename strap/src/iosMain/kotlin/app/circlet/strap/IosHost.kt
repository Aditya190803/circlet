package app.circlet.strap

import app.circlet.core.StrapState
import platform.Foundation.NSUserDefaults

/**
 * iOS process hooks for [StrapLink].
 *
 * Unlike Android, iOS has no foreground service, WorkManager watchdog, CompanionDeviceManager,
 * or incoming-call notification listener. Background reconnection is kept alive by CoreBluetooth
 * pending `connectPeripheral` requests and state restoration (`bluetooth-central` background mode).
 */
internal class IosHost(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : StrapHost {
    override fun onPaired(address: String, askToAssociate: Boolean) {
        defaults.setObject(address, forKey = KEY_PAIRED_IDENTIFIER)
    }

    override fun onForgotten() {
        defaults.removeObjectForKey(KEY_PAIRED_IDENTIFIER)
    }

    override fun notify(state: StrapState) = Unit

    internal fun pairedIdentifier(): String? = defaults.stringForKey(KEY_PAIRED_IDENTIFIER)

    private companion object {
        const val KEY_PAIRED_IDENTIFIER = "circlet_strap.paired_peripheral_id"
    }
}
