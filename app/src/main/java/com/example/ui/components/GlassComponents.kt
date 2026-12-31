package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.OutfitFontFamily

/**
 * Ambient deep gradient background baked once per theme palette into a compact smooth ImageBitmap
 * so every scroll frame performs ONE cheap GPU blit instead of 4 overlapping full-screen shaders.
 */
@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlassPalette.current
    val backdropBitmap = remember(palette) {
        val bw = 180
        val bh = 320
        val bmp = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.DITHER_FLAG)

        fun Color.toAndroidInt(): Int {
            val a = (alpha * 255f).toInt().coerceIn(0, 255)
            val r = (red * 255f).toInt().coerceIn(0, 255)
            val g = (green * 255f).toInt().coerceIn(0, 255)
            val b = (blue * 255f).toInt().coerceIn(0, 255)
            return android.graphics.Color.argb(a, r, g, b)
        }

        paint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, bh.toFloat(),
            palette.backgroundBase.toAndroidInt(),
            palette.backgroundGradientEnd.toAndroidInt(),
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), paint)

        fun drawOrb(cx: Float, cy: Float, radius: Float, color: Color) {
            paint.shader = android.graphics.RadialGradient(
                cx, cy, radius,
                color.toAndroidInt(),
                android.graphics.Color.TRANSPARENT,
                android.graphics.Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, paint)
        }

        drawOrb(bw * 0.14f, bh * 0.08f, bw * 0.72f, palette.orbPrimary)
        drawOrb(bw * 0.90f, bh * 0.36f, bw * 0.65f, palette.orbSecondary)
        drawOrb(bw * 0.25f, bh * 0.88f, bw * 0.70f, palette.orbTertiary)

        bmp.asImageBitmap()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val dstSize = androidx.compose.ui.unit.IntSize(
                    size.width.toInt().coerceAtLeast(1),
                    size.height.toInt().coerceAtLeast(1)
                )
                onDrawBehind {
                    drawImage(
                        image = backdropBitmap,
                        dstSize = dstSize,
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Low
                    )
                }
            },
        content = content
    )
}

/**
 * Sleek rounded GlassCard with translucent fill and a 1dp linear-gradient specular border.
 * Caches shape and gradient brushes for zero-jank scrolling inside lazy grids/lists.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlassPalette.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val fillBrush = remember(palette, elevated) {
        if (elevated) {
            Brush.verticalGradient(
                listOf(palette.glassElevatedFillTop, palette.glassElevatedFillBottom)
            )
        } else {
            Brush.linearGradient(
                colors = listOf(palette.glassFillTop, palette.glassFillBottom)
            )
        }
    }
    val borderBrush = remember(palette) {
        Brush.linearGradient(
            colors = listOf(palette.glassBorderTop, palette.glassBorderBottom)
        )
    }

    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = ripple(color = palette.accent),
            role = Role.Button,
            onClick = onClick
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(fillBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(clickModifier),
        content = content
    )
}

/**
 * Floating pill container used in Reader HUDs, toolbars, and quick toggles.
 */
@Composable
fun GlassHudPill(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlassPalette.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val borderBrush = remember(palette) {
        Brush.linearGradient(
            colors = listOf(palette.hudBorder, palette.glassBorderBottom)
        )
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.hudFill)
            .border(width = 1.dp, brush = borderBrush, shape = shape),
        content = content
    )
}

/**
 * Kuro-Reader-inspired Neko Reader wordmark logo:
 * Bold rounded pill capsule containing the crisp "Neko" name directly beside the minimal
 * 3-book bookshelf silhouette (two upright, one leaning) with a cyan bookmark notch,
 * paired with bold spaced uppercase "READER" directly underneath.
 */
@Composable
fun NekoBrandMark(
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val palette = LocalGlassPalette.current
    val pillBg = if (palette.isDark) Color(0xFFF6F8FC) else Color(0xFF0E1118)
    val pillFg = if (palette.isDark) Color(0xFF0E1118) else Color(0xFFF6F8FC)
    val accentColor = palette.accent
    val pillShape = remember { RoundedCornerShape(13.dp) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(pillBg)
                .padding(
                    horizontal = if (compact) 9.dp else 11.dp,
                    vertical = if (compact) 4.dp else 4.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Neko",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 16.sp else 19.sp,
                lineHeight = if (compact) 18.sp else 21.sp,
                letterSpacing = (-0.5).sp,
                color = pillFg
            )
            Spacer(Modifier.width(if (compact) 5.dp else 6.dp))
            Canvas(modifier = Modifier.size(if (compact) 16.dp else 19.dp)) {
                val w = size.width
                val h = size.height
                val shelfY = h * 0.78f

                // Horizontal shelf bar
                drawLine(
                    color = pillFg,
                    start = Offset(w * 0.04f, shelfY),
                    end = Offset(w * 0.96f, shelfY),
                    strokeWidth = h * 0.11f,
                    cap = StrokeCap.Round
                )

                val bookW = w * 0.19f
                val bookH = h * 0.56f
                val bookTop = shelfY - bookH - h * 0.07f

                // Two upright books
                drawRoundRect(
                    color = pillFg,
                    topLeft = Offset(w * 0.10f, bookTop),
                    size = Size(bookW, bookH),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )
                drawRoundRect(
                    color = pillFg,
                    topLeft = Offset(w * 0.34f, bookTop + h * 0.05f),
                    size = Size(bookW, bookH - h * 0.05f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )

                // Leaning third book
                rotate(degrees = -22f, pivot = Offset(w * 0.72f, shelfY - h * 0.07f)) {
                    drawRoundRect(
                        color = pillFg,
                        topLeft = Offset(w * 0.64f, bookTop + h * 0.02f),
                        size = Size(bookW, bookH - h * 0.02f),
                        cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                    )
                    drawRect(
                        color = accentColor,
                        topLeft = Offset(w * 0.64f, bookTop + h * 0.14f),
                        size = Size(bookW, h * 0.07f)
                    )
                }

                // Tiny cyan bookmark notch hanging from shelf
                val notch = Path().apply {
                    moveTo(w * 0.74f, shelfY)
                    lineTo(w * 0.90f, shelfY)
                    lineTo(w * 0.90f, h * 0.99f)
                    lineTo(w * 0.82f, h * 0.90f)
                    lineTo(w * 0.74f, h * 0.99f)
                    close()
                }
                drawPath(path = notch, color = accentColor)
            }
        }

        if (!compact) {
            Text(
                text = "READER",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 10.sp,
                lineHeight = 11.sp,
                letterSpacing = 3.2.sp,
                color = palette.textPrimary
            )
        }
    }
}

/**
 * Tiny dot separator for metadata strings.
 */
@Composable
fun GlassDotSeparator(color: Color = LocalGlassPalette.current.textMuted) {
    Box(
        modifier = Modifier
            .size(3.dp)
            .clip(CircleShape)
            .background(color)
    )
}
