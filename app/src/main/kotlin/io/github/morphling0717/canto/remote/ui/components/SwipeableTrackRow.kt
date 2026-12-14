package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.morphling0717.canto.remote.core.design.CantoHaptics
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Spring-physics left/right swipeable track row:
 * - Zero resting curtain bleed when `offset == 0`
 * - Haptic threshold click on crossing commit distance
 * - Snaps back with physical spring after firing right (promote/play) or left (delete/blacklist) action
 */
@Composable
fun SwipeableTrackRow(
    rightLabel: String? = null,
    rightIcon: ImageVector? = null,
    rightColor: Color = Color(0xFF10B981),
    onSwipeRight: (() -> Unit)? = null,
    leftLabel: String? = null,
    leftIcon: ImageVector? = null,
    leftColor: Color = Color(0xFFE11D48),
    onSwipeLeft: (() -> Unit)? = null,
    haptics: CantoHaptics? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { 78.dp.toPx() }
    val maxSwipePx = with(density) { 124.dp.toPx() }
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var crossed by remember { mutableStateOf(false) }

    val latestSwipeRight by rememberUpdatedState(onSwipeRight)
    val latestSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val latestHaptics by rememberUpdatedState(haptics)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)),
    ) {
        val dx = offsetX.value
        if (abs(dx) > 2f) {
            val isRight = dx > 0f
            val bgCol = if (isRight) rightColor else leftColor
            val label = if (isRight) rightLabel else leftLabel
            val icon = if (isRight) rightIcon else leftIcon
            val alpha = (abs(dx) / thresholdPx).coerceIn(0.25f, 1f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(bgCol.copy(alpha = alpha * 0.92f))
                    .padding(horizontal = 18.dp),
                contentAlignment = if (isRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    if (!label.isNullOrBlank()) {
                        Text(
                            text = label,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val cur = offsetX.value
                            val rightCb = latestSwipeRight
                            val leftCb = latestSwipeLeft
                            if (cur >= thresholdPx && rightCb != null) {
                                latestHaptics?.commit()
                                rightCb()
                            } else if (cur <= -thresholdPx && leftCb != null) {
                                latestHaptics?.warning()
                                leftCb()
                            }
                            crossed = false
                            scope.launch {
                                offsetX.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                        },
                        onDragCancel = {
                            crossed = false
                            scope.launch { offsetX.animateTo(0f) }
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val hasRight = latestSwipeRight != null
                            val hasLeft = latestSwipeLeft != null
                            if (!hasRight && !hasLeft) return@detectHorizontalDragGestures
                            val minAllowed = if (hasLeft) -maxSwipePx else 0f
                            val maxAllowed = if (hasRight) maxSwipePx else 0f
                            val next = (offsetX.value + dragAmount).coerceIn(minAllowed, maxAllowed)
                            val nowCrossed = abs(next) >= thresholdPx
                            if (nowCrossed && !crossed) {
                                crossed = true
                                latestHaptics?.tick()
                            } else if (!nowCrossed && crossed) {
                                crossed = false
                            }
                            scope.launch { offsetX.snapTo(next) }
                        },
                    )
                },
        ) {
            content()
        }
    }
}
