package com.purrs.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.PurrsConstants
import kotlinx.coroutines.delay
import kotlin.random.Random

private data class PurrParticle(
    val id: String,
    val glyph: String,
    val leftFraction: Float,
    val driftDp: Float,
    val delayMs: Long,
)

/**
 * Floating 🐾 / 💕 particle overlay matching Purrs web's spawnPurrParticles() + @keyframes purr-float.
 * Non-interactive so taps pass cleanly through to the chat beneath.
 */
@Composable
fun PurrParticleOverlay(
    purrNonce: Int,
    modifier: Modifier = Modifier,
) {
    val activeParticles = remember { mutableStateListOf<PurrParticle>() }

    LaunchedEffect(purrNonce) {
        if (purrNonce <= 0) return@LaunchedEffect
        val burst = PurrsConstants.PURR_PARTICLE_GLYPHS.mapIndexed { idx, glyph ->
            PurrParticle(
                id = "${purrNonce}_$idx",
                glyph = glyph,
                leftFraction = 0.10f + Random.nextFloat() * 0.80f,
                driftDp = (Random.nextFloat() - 0.5f) * 44f,
                delayMs = idx * 180L,
            )
        }
        activeParticles.addAll(burst)
        delay(4200L)
        val burstIds = burst.map { it.id }.toSet()
        activeParticles.removeAll { it.id in burstIds }
    }

    if (activeParticles.isEmpty()) return

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val bottomStartPx = heightPx + with(density) { 12.dp.toPx() }
        val travelPx = heightPx * 0.78f

        activeParticles.forEach { particle ->
            FloatingPurrGlyph(
                particle = particle,
                widthPx = widthPx,
                bottomStartPx = bottomStartPx,
                travelPx = travelPx,
            )
        }
    }
}

@Composable
private fun FloatingPurrGlyph(
    particle: PurrParticle,
    widthPx: Float,
    bottomStartPx: Float,
    travelPx: Float,
) {
    val density = LocalDensity.current
    val driftPx = with(density) { particle.driftDp.dp.toPx() }
    val progress = remember(particle.id) { Animatable(0f) }

    LaunchedEffect(particle.id) {
        if (particle.delayMs > 0L) delay(particle.delayMs)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
        )
    }

    val p = progress.value
    val alpha = when {
        p <= 0f || p >= 1f -> 0f
        p < 0.15f -> (p / 0.15f) * 0.88f
        p < 0.80f -> 0.88f - ((p - 0.15f) / 0.65f) * 0.18f
        else -> ((1f - p) / 0.20f) * 0.70f
    }
    val scale = 0.75f + 0.35f * p
    val xPx = (particle.leftFraction * widthPx) + (driftPx * p)
    val yPx = bottomStartPx - (travelPx * p)

    Text(
        text = particle.glyph,
        fontSize = 22.sp,
        modifier = Modifier.graphicsLayer {
            translationX = xPx
            translationY = yPx
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        },
    )
}
