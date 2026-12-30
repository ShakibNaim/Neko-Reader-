package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.OutfitFontFamily

/**
 * Ambient deep gradient background with subtle soft radial glow orbs so translucent
 * glass cards and floating HUD pills stand out smoothly across Dark, AMOLED, and Light modes.
 */
@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlassPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(palette.backgroundBase, palette.backgroundGradientEnd)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top-left cool cyan glow orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orbPrimary, Color.Transparent),
                    center = Offset(w * 0.14f, h * 0.08f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.14f, h * 0.08f)
            )

            // Mid-right indigo glow orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orbSecondary, Color.Transparent),
                    center = Offset(w * 0.90f, h * 0.36f),
                    radius = w * 0.65f
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.90f, h * 0.36f)
            )

            // Bottom-left teal glow orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orbTertiary, Color.Transparent),
                    center = Offset(w * 0.25f, h * 0.88f),
                    radius = w * 0.70f
                ),
                radius = w * 0.70f,
                center = Offset(w * 0.25f, h * 0.88f)
            )
        }
        content()
    }
}

/**
 * Sleek rounded GlassCard with translucent fill and a 1dp linear-gradient specular border.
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
    val shape = RoundedCornerShape(cornerRadius)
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
    val shape = RoundedCornerShape(cornerRadius)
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
 * Signature Neko Reader brand lockup inspired by the crisp rounded-pill bookshelf logo:
 * rounded cat-ear badge with two upright books, one leaning book, shelf line, and bookmark notch.
 */
@Composable
fun NekoBrandMark(
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val palette = LocalGlassPalette.current
    val badgeBg = if (palette.isDark) Color(0xFFF5F7FC) else Color(0xFF0E1118)
    val badgeFg = if (palette.isDark) Color(0xFF0E1118) else Color(0xFFF5F7FC)
    val accentColor = palette.accent
    val iconSize = if (compact) 34.dp else 40.dp

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Cat-ear pill silhouette
                val bodyTop = h * 0.20f
                val path = Path().apply {
                    moveTo(w * 0.14f, h * 0.34f)
                    lineTo(w * 0.20f, h * 0.06f)
                    lineTo(w * 0.38f, bodyTop)
                    lineTo(w * 0.62f, bodyTop)
                    lineTo(w * 0.80f, h * 0.06f)
                    lineTo(w * 0.86f, h * 0.34f)
                    quadraticTo(w * 0.96f, h * 0.36f, w * 0.96f, h * 0.56f)
                    quadraticTo(w * 0.96f, h * 0.94f, w * 0.62f, h * 0.94f)
                    lineTo(w * 0.38f, h * 0.94f)
                    quadraticTo(w * 0.04f, h * 0.94f, w * 0.04f, h * 0.56f)
                    quadraticTo(w * 0.04f, h * 0.36f, w * 0.14f, h * 0.34f)
                    close()
                }
                drawPath(path = path, color = badgeBg)

                // Shelf bar
                val shelfY = h * 0.72f
                drawLine(
                    color = badgeFg,
                    start = Offset(w * 0.20f, shelfY),
                    end = Offset(w * 0.80f, shelfY),
                    strokeWidth = h * 0.055f,
                    cap = StrokeCap.Round
                )

                // Two upright books
                val bookW = w * 0.11f
                val bookH = h * 0.34f
                val bookTop = shelfY - bookH - h * 0.03f
                drawRoundRect(
                    color = badgeFg,
                    topLeft = Offset(w * 0.24f, bookTop),
                    size = Size(bookW, bookH),
                    cornerRadius = CornerRadius(w * 0.025f, w * 0.025f)
                )
                drawRoundRect(
                    color = badgeFg,
                    topLeft = Offset(w * 0.38f, bookTop + h * 0.02f),
                    size = Size(bookW, bookH - h * 0.02f),
                    cornerRadius = CornerRadius(w * 0.025f, w * 0.025f)
                )

                // One leaning book
                rotate(degrees = -22f, pivot = Offset(w * 0.60f, shelfY - h * 0.03f)) {
                    drawRoundRect(
                        color = badgeFg,
                        topLeft = Offset(w * 0.55f, bookTop + h * 0.01f),
                        size = Size(bookW, bookH - h * 0.01f),
                        cornerRadius = CornerRadius(w * 0.025f, w * 0.025f)
                    )
                    // Subtle cyan spine highlight
                    drawRect(
                        color = accentColor,
                        topLeft = Offset(w * 0.55f, bookTop + h * 0.08f),
                        size = Size(bookW, h * 0.03f)
                    )
                }

                // Cyan bookmark notch hanging from shelf
                val notchPath = Path().apply {
                    moveTo(w * 0.67f, shelfY)
                    lineTo(w * 0.75f, shelfY)
                    lineTo(w * 0.75f, h * 0.87f)
                    lineTo(w * 0.71f, h * 0.81f)
                    lineTo(w * 0.67f, h * 0.87f)
                    close()
                }
                drawPath(path = notchPath, color = accentColor)
            }
        }

        if (!compact) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "Neko",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 23.sp,
                    letterSpacing = (-0.6).sp,
                    color = palette.textPrimary
                )
                Box(
                    modifier = Modifier
                        .padding(bottom = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.accentSoft)
                        .border(1.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "READER",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        letterSpacing = 1.0.sp
                    )
                }
            }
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
