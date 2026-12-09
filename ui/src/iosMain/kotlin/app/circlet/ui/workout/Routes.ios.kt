package app.circlet.ui.workout

import androidx.compose.runtime.Composable

// The iPhone records no routes, so the screens never show the controls that would call these.
@Composable
internal actual fun rememberLocationRequest(onResult: () -> Unit): () -> Unit = onResult

@Composable
internal actual fun rememberGpxSaver(gpx: () -> String?, onSaved: (Boolean) -> Unit): (fileName: String) -> Unit = {}
