package lab.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lab.app.R
import lab.app.ui.theme.LabPrimary
import lab.app.ui.theme.LabSecondary
import lab.app.ui.theme.LabSurface

@Composable
internal fun LabBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    cornerRadius: Dp = 15.dp,
    glow: Boolean = true,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (glow) {
                    Modifier.shadow(
                        elevation = size * 0.36f,
                        shape = shape,
                        ambientColor = LabPrimary.copy(alpha = 0.26f),
                        spotColor = LabPrimary.copy(alpha = 0.26f),
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        LabSurface.copy(alpha = 0.92f),
                        LabPrimary.copy(alpha = 0.28f),
                        LabSecondary.copy(alpha = 0.20f),
                    )
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.lab_mark),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size * 0.78f)
                .clip(RoundedCornerShape(cornerRadius * 0.72f)),
        )
    }
}
