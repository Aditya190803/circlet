package app.circlet.ui.more

import androidx.compose.runtime.Composable

/** iOS lets an app play a loud sound on silent only with Apple's critical-alerts approval, so there is nothing to set. */
@Composable
actual fun FindPhoneRow(on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) = Unit
