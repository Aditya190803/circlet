package app.circlet.ui.more

import androidx.compose.runtime.Composable

/** Whether three double taps on the strap ring this phone. Android only. */
@Composable
expect fun FindPhoneRow(on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit)
