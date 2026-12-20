package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Interactive Obsidian & Gold splash screen (~1.4s duration with instant tap-to-skip).
 * Features the star-free brushed-gold wordmark with a subtle expanding acoustic horizon rule.
 */
@Composable
fun SplashScreen(
    onFinished: () -> Unit,
) {
    val logoAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.95f) }
    val lineProgress = remember { Animatable(0f) }
    val signatureAlpha = remember { Animatable(0f) }

    val primaryGold = MaterialTheme.colorScheme.primary
    val mutedGold = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(1f, animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        launch {
            logoScale.animateTo(1f, animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing))
        }
        launch {
            delay(180L)
            lineProgress.animateTo(1f, animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
        launch {
            delay(220L)
            signatureAlpha.animateTo(1f, animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        delay(1400L)
        onFinished()
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onFinished,
                )
                .testTag("splash_screen"),
            contentAlignment = Alignment.Center,
        ) {
            // Subtle warm radial glow behind the wordmark
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height * 0.46f)
                val radius = size.minDimension * 0.56f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryGold.copy(alpha = 0.08f * logoAlpha.value),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                    center = center,
                    radius = radius,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 310.dp)
                        .fillMaxWidth(0.76f)
                        .aspectRatio(2.27f)
                        .graphicsLayer {
                            alpha = logoAlpha.value
                            scaleX = logoScale.value
                            scaleY = logoScale.value
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.istraq_wordmark_transparent),
                        contentDescription = "استراق",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Subtle expanding acoustic hairline accent (no star/sparkle)
                Canvas(
                    modifier = Modifier
                        .widthIn(max = 180.dp)
                        .fillMaxWidth(0.45f)
                        .height(3.dp)
                ) {
                    val halfSpan = (size.width / 2f) * lineProgress.value
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    if (halfSpan > 1f) {
                        drawLine(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    primaryGold.copy(alpha = 0.78f * logoAlpha.value),
                                    Color.Transparent,
                                ),
                                startX = cx - halfSpan,
                                endX = cx + halfSpan,
                            ),
                            start = Offset(cx - halfSpan, cy),
                            end = Offset(cx + halfSpan, cy),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "تطوير: ربيع العراقي",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.3.sp,
                    ),
                    color = primaryGold.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        alpha = signatureAlpha.value
                    },
                )
            }

            Text(
                text = "المس للتخطي",
                style = MaterialTheme.typography.bodyMedium,
                color = mutedGold.copy(alpha = 0.55f * signatureAlpha.value),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 42.dp),
            )
        }
    }
}
