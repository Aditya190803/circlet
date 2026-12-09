package app.circlet.ui.more

import androidx.compose.runtime.Composable
import app.circlet.core.UserSettings

/** iOS lets no app read other apps' call notifications, so there is nothing to set. */
@Composable
actual fun CallBuzzCard(settings: UserSettings, onChange: (UserSettings) -> Unit) = Unit
