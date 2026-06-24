package lab.app.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle

@Composable
internal fun LabAnnotatedText(
    text: AnnotatedString,
    annotationTag: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    onAnnotationClick: (String) -> Unit,
) {
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val latestClick by rememberUpdatedState(onAnnotationClick)

    Text(
        text = text,
        style = style,
        color = color,
        onTextLayout = { textLayout = it },
        modifier = modifier.pointerInput(text, annotationTag) {
            detectTapGestures { position ->
                val offset = textLayout?.getOffsetForPosition(position) ?: return@detectTapGestures
                text.getStringAnnotations(
                    tag = annotationTag,
                    start = offset,
                    end = offset,
                ).firstOrNull()?.let { annotation ->
                    latestClick(annotation.item)
                }
            }
        },
    )
}
