package app.circlet.ui

import androidx.compose.runtime.Composable

/** The phone's own 12/24-hour setting. */
@Composable
expect fun systemUses24HourClock(): Boolean

/** Opens the system's Bluetooth settings, or the app's settings where the system offers no direct page. */
@Composable
expect fun rememberOpenBluetoothSettings(): () -> Unit

/** The installed app's version name, or "" when it cannot be read. */
@Composable
expect fun rememberAppVersion(): String
