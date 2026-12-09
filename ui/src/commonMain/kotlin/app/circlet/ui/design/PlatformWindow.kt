package app.circlet.ui.design

import androidx.compose.runtime.Composable

/** Keeps the display awake while [on]. */
@Composable
expect fun KeepScreenOn(on: Boolean)

/** Handles the system back gesture while [enabled]. */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)
