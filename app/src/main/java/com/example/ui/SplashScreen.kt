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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.graphics.Path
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
 * Subtly winks the 4-point golden sparkle star dot above the letter «ق» in the wordmark.
 */
@Composable
fun SplashScreen(
    onFinished: () -> Unit,
) {
    val logoAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.95f) }
    val glintIntensity = remember { Animatable(0f) }
    val signatureAlpha = remember { Animatable(0f) }

    val primaryGold = MaterialTheme.colorScheme.primary
    val creamText = MaterialTheme.colorScheme.onBackground
    val mutedGold = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(1f, animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        launch {
            logoScale.animateTo(1f, animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing))
        }
        launch {
            delay(220L)
            signatureAlpha.animateTo(1f, animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        launch {
            delay(400L)
            glintIntensity.animateTo(1f, animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing))
            glintIntensity.animateTo(0.15f, animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
            glintIntensity.animateTo(0.75f, animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
            glintIntensity.animateTo(0f, animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing))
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
                val radius = size.minDimension * 0.58f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryGold.copy(alpha = 0.09f * logoAlpha.value),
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
                // Force LTR coordinate space inside wordmark overlay so the star coordinate matches the drawable asset
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .widthIn(max = 310.dp)
                            .fillMaxWidth(0.76f)
                            .aspectRatio(2.7f)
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

                        // Subtle 4-point star wink aligned to the left dot of «ق»
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val g = glintIntensity.value
                            if (g > 0.01f) {
                                val starCenter = Offset(size.width * 0.172f, size.height * 0.185f)
                                val outerR = (size.minDimension * 0.13f) * (0.7f + 0.55f * g)
                                val innerR = outerR * 0.22f

                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            creamText.copy(alpha = 0.6f * g),
                                            primaryGold.copy(alpha = 0.35f * g),
                                            Color.Transparent,
                                        ),
                                        center = starCenter,
                                        radius = outerR * 1.9f,
                                    ),
                                    center = starCenter,
                                    radius = outerR * 1.9f,
                                )

                                val starPath = Path().apply {
                                    moveTo(starCenter.x, starCenter.y - outerR)
                                    lineTo(starCenter.x + innerR, starCenter.y - innerR)
                                    lineTo(starCenter.x + outerR, starCenter.y)
                                    lineTo(starCenter.x + innerR, starCenter.y + innerR)
                                    lineTo(starCenter.x, starCenter.y + outerR)
                                    lineTo(starCenter.x - innerR, starCenter.y + innerR)
                                    lineTo(starCenter.x - outerR, starCenter.y)
                                    lineTo(starCenter.x - innerR, starCenter.y - innerR)
                                    close()
                                }
                                drawPath(
                                    path = starPath,
                                    color = creamText.copy(alpha = 0.92f * g),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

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
