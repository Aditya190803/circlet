package app.circlet.ui.design

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.Composable

/** Keeps the display awake while [on]. */
@Composable
expect fun KeepScreenOn(on: Boolean)

/** Dark status and navigation bar icons on the light theme, light ones on the dark theme. */
@Composable
expect fun SystemBarIcons(dark: Boolean)

/** Hands a picture to the system share sheet, under a file name ending in .png. */
@Composable
expect fun rememberImageSharer(): (ImageBitmap, String) -> Unit

/** Handles the system back gesture while [enabled]. */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)
