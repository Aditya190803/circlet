package app.circlet.ui.more

import androidx.compose.runtime.Composable
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.Toggle

@Composable
actual fun FindPhoneRow(on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Divider()
    ListRow(
        "Find my phone",
        Glyph.Bell,
        "Double tap the strap, wait for its buzz, then double tap again. This phone rings at full volume, even on silent. Double tap once more to stop it.",
        enabled = enabled,
    ) {
        Toggle(on, "Find my phone", enabled = enabled, onChange = onChange)
    }
}
