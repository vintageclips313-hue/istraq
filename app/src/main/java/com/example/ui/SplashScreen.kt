package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.IstraqBrandMark
import com.example.ui.theme.IstraqTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Calm editorial arrival (~1.05s with instant tap-to-skip) featuring the approved
 * Concept 3 Split Capsule mark on Warm Ivory or Deep Charcoal.
 */
@Composable
fun SplashScreen(
    onFinished: () -> Unit,
) {
    val c = IstraqTheme.colors
    val markAlpha = remember { Animatable(0f) }
    val markScale = remember { Animatable(0.92f) }
    val ruleProgress = remember { Animatable(0f) }
    val copyAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            markAlpha.animateTo(1f, animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing))
        }
        launch {
            markScale.animateTo(1f, animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing))
        }
        launch {
            delay(140L)
            ruleProgress.animateTo(1f, animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing))
        }
        launch {
            delay(180L)
            copyAlpha.animateTo(1f, animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing))
        }
        delay(1050L)
        onFinished()
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.background)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onFinished,
                )
                .testTag("splash_screen"),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
            ) {
                IstraqBrandMark(
                    modifier = Modifier
                        .width(124.dp)
                        .height(62.dp)
                        .graphicsLayer {
                            alpha = markAlpha.value
                            scaleX = markScale.value
                            scaleY = markScale.value
                        },
                )

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = c.textPrimary,
                    modifier = Modifier.graphicsLayer { alpha = markAlpha.value },
                )

                Spacer(modifier = Modifier.height(14.dp))

                Canvas(
                    modifier = Modifier
                        .widthIn(max = 120.dp)
                        .fillMaxWidth(0.32f)
                        .height(2.dp),
                ) {
                    val halfSpan = (size.width / 2f) * ruleProgress.value
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    if (halfSpan > 1f) {
                        drawLine(
                            color = c.gold.copy(alpha = 0.72f * markAlpha.value),
                            start = Offset(cx - halfSpan, cy),
                            end = Offset(cx + halfSpan, cy),
                            strokeWidth = 1.5.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.hero_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = copyAlpha.value },
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 40.dp)
                    .graphicsLayer { alpha = copyAlpha.value },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "تطوير: ربيع العراقي",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = c.gold,
                )
                Text(
                    text = "المس للتخطي",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textMuted,
                )
            }
        }
    }
}
