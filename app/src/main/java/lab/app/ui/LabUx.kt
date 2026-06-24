package lab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lab.app.ui.theme.LabBackground
import lab.app.ui.theme.LabBackgroundGradientTop
import lab.app.ui.theme.LabControlShadow
import lab.app.ui.theme.LabOnSurface
import lab.app.ui.theme.LabScrim
import lab.app.ui.theme.LabSurface
import lab.app.ui.theme.LabSurfaceHigh

internal val LabPanelShape = RoundedCornerShape(28.dp)
internal val LabControlShape = RoundedCornerShape(999.dp)

@Composable
internal fun LabScreenFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                listOf(
                    LabBackgroundGradientTop,
                    LabBackground,
                    LabSurface,
                )
            )
        ),
        content = content,
    )
}

@Composable
internal fun LabGlassPanel(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = LabPanelShape,
    shadow: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .shadow(
                elevation = shadow,
                shape = shape,
                ambientColor = LabScrim.copy(alpha = 0.30f),
                spotColor = LabScrim.copy(alpha = 0.30f),
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        LabSurface.copy(alpha = 0.98f),
                        LabSurfaceHigh.copy(alpha = 0.94f),
                    )
                )
            ),
        content = content,
    )
}

@Composable
internal fun LabCircleIconButton(
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    containerColor: Color = LabSurface,
    iconTint: Color = LabOnSurface,
) {
    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = 12.dp,
                shape = CircleShape,
                ambientColor = LabControlShadow.copy(alpha = 0.85f),
                spotColor = LabControlShadow.copy(alpha = 0.85f),
            )
            .clip(CircleShape)
            .background(if (enabled) containerColor else containerColor.copy(alpha = 0.55f))
            .labClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            iconPainter != null -> Icon(
                painter = iconPainter,
                contentDescription = contentDescription,
                tint = if (enabled) iconTint else iconTint.copy(alpha = 0.4f),
            )

            icon != null -> Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) iconTint else iconTint.copy(alpha = 0.4f),
            )
        }
    }
}
