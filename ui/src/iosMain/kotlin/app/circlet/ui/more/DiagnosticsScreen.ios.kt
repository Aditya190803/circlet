package app.circlet.ui.more

import androidx.compose.runtime.Composable

/** The iPhone build has no file picker, so the log is not offered for saving. */
@Composable
internal actual fun rememberSaveLog(text: suspend () -> String): (() -> Unit)? = null
