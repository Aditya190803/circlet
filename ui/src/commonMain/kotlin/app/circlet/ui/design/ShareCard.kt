package app.circlet.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Shows a picture of [content] as it will be sent, and hands it to the share sheet. [fileName] ends in .png. */
@Composable
fun ShareSheet(title: String, subtitle: String, fileName: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val share = rememberImageSharer()
    Sheet("Share", onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(Shapes.card)
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }
                .background(Palette.BgBottom)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("CIRCLET", style = wordmark(15.sp))
            Spacer(Modifier.height(14.dp))
            Text(title, style = title(18.sp))
            Text(subtitle, style = label(12.sp))
            Spacer(Modifier.height(18.dp))
            content()
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Share image") {
            scope.launch {
                share(layer.toImageBitmap(), fileName)
                onDismiss()
            }
        }
    }
}
