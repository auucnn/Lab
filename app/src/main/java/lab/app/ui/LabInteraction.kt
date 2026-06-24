package lab.app.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalView

internal enum class LabHaptic {
    None,
    Tap,
    Confirm,
    Reject,
    LongPress,
}

private val LabPressEasing = CubicBezierEasing(0.22f, 0.84f, 0.18f, 1f)


internal fun Modifier.labPress(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    haptic: Boolean = true,
    onClick: () -> Unit,
): Modifier = labClickable(
    enabled = enabled,
    haptic = if (haptic) LabHaptic.Tap else LabHaptic.None,
    pressedScale = pressedScale,
    onClick = onClick,
)

internal fun Modifier.labLifted(
    elevation: Dp,
    shape: Shape,
    shadowColor: Color,
): Modifier = shadow(
    elevation = elevation,
    shape = shape,
    ambientColor = shadowColor,
    spotColor = shadowColor,
)

internal fun Modifier.labClickable(
    enabled: Boolean = true,
    haptic: LabHaptic = LabHaptic.Tap,
    pressedScale: Float = 0.97f,
    onClick: () -> Unit,
): Modifier = composed {
    val view = LocalView.current
    val latestClick by rememberUpdatedState(onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) pressedScale else 1f,
        animationSpec = tween(durationMillis = 140, easing = LabPressEasing),
        label = "lab_press_scale",
    )

    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.clickable(
        enabled = enabled,
        interactionSource = interactionSource,
        indication = null,
    ) {
        performLabHaptic(view, haptic)
        latestClick()
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.labCombinedClickable(
    enabled: Boolean = true,
    haptic: LabHaptic = LabHaptic.Tap,
    pressedScale: Float = 0.985f,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
): Modifier = composed {
    val view = LocalView.current
    val latestClick by rememberUpdatedState(onClick)
    val latestLongClick by rememberUpdatedState(onLongClick)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) pressedScale else 1f,
        animationSpec = tween(durationMillis = 140, easing = LabPressEasing),
        label = "lab_combined_press_scale",
    )

    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.combinedClickable(
        enabled = enabled,
        interactionSource = interactionSource,
        indication = null,
        onClick = {
            performLabHaptic(view, haptic)
            latestClick()
        },
        onLongClick = latestLongClick?.let { longClick ->
            {
                performLabHaptic(view, LabHaptic.LongPress)
                longClick()
            }
        },
    )
}

@Composable
internal fun rememberLabHapticClick(
    haptic: LabHaptic = LabHaptic.Tap,
    onClick: () -> Unit,
): () -> Unit {
    val view = LocalView.current
    val latestClick by rememberUpdatedState(onClick)
    return remember(view, haptic) {
        {
            performLabHaptic(view, haptic)
            latestClick()
        }
    }
}

private fun performLabHaptic(
    view: View,
    haptic: LabHaptic,
) {
    val feedback = when (haptic) {
        LabHaptic.None -> return
        LabHaptic.Tap -> HapticFeedbackConstants.KEYBOARD_TAP
        LabHaptic.Confirm -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        LabHaptic.Reject -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        LabHaptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
    }
    view.performHapticFeedback(
        feedback,
        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
    )
}
