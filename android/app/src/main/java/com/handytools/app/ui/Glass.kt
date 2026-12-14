package com.handytools.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The Figma look (13 Dec, Manan: "it needs to match what you showed"), the same as the iPhone's Glass.swift: every page
 * on one aurora night, everything on it glass — see-through violet with a lit edge, brightest at the top-left — the one
 * action a lime pill, anything else an outlined pill. The shared pieces in Theme.kt use these on the Aurora theme, so
 * every screen takes the look without being touched.
 */
object Look {
    val Navy = Color(0xFF070620)
    val Violet = Color(0xFF8D7CFF)
    val Blue = Color(0xFF4C6BFF)
    val Lime = Color(0xFFC8F560)
    val GlassFill = Color(0xFF1A1650)
}

/** True on the Aurora theme. */
@Composable
fun isAurora(): Boolean = LocalTenzyTheme.current == TenzyTheme.AURORA

/** The aurora night behind every screen. */
@Composable
fun AuroraGround(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Look.Navy)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            // Deep indigo washes, then the bright blue-violet ribbon from the top-right, then a violet pool lower left.
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0B0A2E), Color(0xFF16145A), Color(0xFF0A0A2C))))
            drawRect(Brush.radialGradient(listOf(Color(0xFF3A4BFF).copy(alpha = 0.55f), Color.Transparent), center = Offset(w * 0.95f, h * 0.18f), radius = w * 0.9f))
            drawRect(Brush.radialGradient(listOf(Color(0xFF6F8BFF).copy(alpha = 0.35f), Color.Transparent), center = Offset(w * 0.7f, h * 0.02f), radius = w * 0.6f))
            drawRect(Brush.radialGradient(listOf(Color(0xFF7A3CFF).copy(alpha = 0.40f), Color.Transparent), center = Offset(w * 0.05f, h * 0.55f), radius = w * 0.85f))
            drawRect(Brush.radialGradient(listOf(Color(0xFF2E1A86).copy(alpha = 0.55f), Color.Transparent), center = Offset(w * 0.9f, h * 0.95f), radius = w * 0.8f))
            drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Look.Navy.copy(alpha = 0.55f)))
        }
    }
}

/** Glass panel: see-through violet, a lit edge, and a soft glow in the edge colour. */
fun Modifier.glass(radius: Dp = 22.dp, tint: Color? = null, hero: Boolean = false): Modifier {
    val shape: Shape = RoundedCornerShape(radius)
    val edge = tint ?: Look.Violet
    return this
        .shadow(if (hero) 14.dp else 6.dp, shape, ambientColor = edge.copy(alpha = 0.5f), spotColor = edge.copy(alpha = 0.5f))
        .clip(shape)
        .background(Look.GlassFill.copy(alpha = 0.62f))
        .background(Brush.linearGradient(listOf((tint ?: Color(0xFF5A4BFF)).copy(alpha = if (tint == null) 0.22f else 0.34f), (tint ?: Color(0xFF2A2380)).copy(alpha = 0.06f))))
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.08f), 0.5f to Color.Transparent))
        .border(if (hero) 1.6.dp else 1.2.dp, Brush.linearGradient(listOf(edge.copy(alpha = 0.95f), Look.Blue.copy(alpha = 0.45f), edge.copy(alpha = 0.30f), edge.copy(alpha = 0.6f))), shape)
}
