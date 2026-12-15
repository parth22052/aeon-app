package app.helio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** Keep the ink on plain paper; the illustration can grow independently of the text. */
@Composable
internal fun JournalCover(art: Int, paper: Color, content: @Composable ColumnScope.() -> Unit) {
    val large = LocalDensity.current.fontScale > 1.3f
    val textWidth = if (large) 0.82f else 0.62f
    Box(Modifier.fillMaxWidth().heightIn(min = 154.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            Image(painterResource(art), contentDescription = null,
                modifier = Modifier.fillMaxWidth(0.49f).fillMaxHeight(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                0f to paper, (textWidth - 0.10f) to paper, (textWidth + 0.11f) to paper.copy(alpha = 0.58f),
                1f to Color.Transparent,
            )))
        }
        Column(Modifier.fillMaxWidth(textWidth).padding(start = Space.xl, top = Space.l, bottom = Space.l), content = content)
    }
}
