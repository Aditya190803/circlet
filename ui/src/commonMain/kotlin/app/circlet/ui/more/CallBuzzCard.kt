package app.circlet.ui.more

import androidx.compose.runtime.Composable
import app.circlet.core.UserSettings

/** Which apps' ringing calls buzz the strap, and the notification access that makes it work. Android only. */
@Composable
expect fun CallBuzzCard(settings: UserSettings, onChange: (UserSettings) -> Unit)
