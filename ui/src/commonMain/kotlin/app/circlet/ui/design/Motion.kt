package app.circlet.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay

/** Standard smooth exponential ease-out curve for dials, charts, and screen glides. */
val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Standard smooth deceleration curve for short UI transitions. */
val EaseOutCubic = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

fun <T> springSnappy() = spring<T>(dampingRatio = 0.72f, stiffness = 520f)
fun <T> springGentle() = spring<T>(dampingRatio = 0.82f, stiffness = 360f)
fun <T> springBouncy() = spring<T>(dampingRatio = 0.58f, stiffness = 460f)
fun <T> springGlide() = spring<T>(dampingRatio = 0.78f, stiffness = 460f)

/**
 * Tactile press interaction: smoothly scales the surface down with a spring while pressed,
 * clips a subtle translucent ripple inside the caller's shape, and fires a crisp haptic tick.
 */
fun Modifier.pressable(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    haptic: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 600f),
        label = "pressScale",
    )
    val haptics = LocalHapticFeedback.current
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactions,
            indication = ripple(color = Palette.White.copy(alpha = 0.14f)),
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = {
                if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        )
}

/**
 * Animates a 0..1 reveal fraction whenever [key] changes, with optional stagger [delayMs].
 * Key it on whether there is anything to draw, never on the values: today's readings change while
 * the screen is open, and each change would wipe the chart and draw it again.
 * Used for charts, bars, and rings so they glide in smoothly on entry rather than popping statically.
 */
@Composable
fun rememberReveal(key: Any?, durationMs: Int = 620, delayMs: Int = 0): Float {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(key) {
        anim.snapTo(0f)
        if (delayMs > 0) delay(delayMs.toLong())
        anim.animateTo(1f, tween(durationMs, easing = EaseOutExpo))
    }
    return anim.value
}

/** Animated diagonal shimmer brush for loading skeletons. */
@Composable
fun shimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerX",
    )
    return Brush.linearGradient(
        colors = listOf(
            Palette.ShimmerLow,
            Palette.ShimmerHigh,
            Palette.ShimmerLow,
        ),
        start = Offset(x, 0f),
        end = Offset(x + 260f, 120f),
    )
}
