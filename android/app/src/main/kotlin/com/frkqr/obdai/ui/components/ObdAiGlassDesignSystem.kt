package com.frkqr.obdai.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frkqr.obdai.ui.theme.CockpitPalette
import com.frkqr.obdai.ui.viewmodel.CockpitBottomTab

@Composable
fun AmbientObsidianBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF040812),
                        Color(0xFF071122),
                        Color(0xFF050A15)
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CockpitPalette.ElectricCyan.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.15f, size.height * 0.10f),
                    radius = size.width * 0.72f
                ),
                radius = size.width * 0.72f,
                center = Offset(size.width * 0.15f, size.height * 0.10f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CockpitPalette.ElectricBlue.copy(alpha = 0.13f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.42f),
                    radius = size.width * 0.68f
                ),
                radius = size.width * 0.68f,
                center = Offset(size.width * 0.88f, size.height * 0.42f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CockpitPalette.SafeEmerald.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.22f, size.height * 0.88f),
                    radius = size.width * 0.65f
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.22f, size.height * 0.88f)
            )
        }
        CompositionLocalProvider(LocalContentColor provides CockpitPalette.TextPrimary) {
            content()
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    accentGlowColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = if (accentGlowColor != null) {
        Brush.linearGradient(
            colors = listOf(
                accentGlowColor.copy(alpha = 0.55f),
                Color.White.copy(alpha = 0.12f),
                accentGlowColor.copy(alpha = 0.22f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.07f),
                Color.White.copy(alpha = 0.12f)
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xD6121F36),
                        Color(0xBF0B1424)
                    )
                )
            )
            .border(1.dp, borderBrush, shape)
    ) {
        CompositionLocalProvider(LocalContentColor provides CockpitPalette.TextPrimary) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
fun NeonCornerGaugeCard(
    valueText: String,
    labelText: String,
    progressFraction: Float,
    startColor: Color,
    endColor: Color = startColor,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    val clamped = progressFraction.coerceIn(0.06f, 0.96f)

    Box(
        modifier = modifier
            .height(104.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xE6131D2E),
                        Color(0xD90D1422)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.20f),
                        Color.White.copy(alpha = 0.05f)
                    )
                ),
                shape = shape
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val insetH = 12.dp.toPx()
            val insetTop = 12.dp.toPx()
            val insetBottom = 18.dp.toPx()
            val cornerR = 13.dp.toPx()

            val left = insetH
            val top = insetTop
            val right = size.width - insetH
            val bottom = size.height - insetBottom

            val railPath = Path().apply {
                moveTo(left, bottom)
                lineTo(left, top + cornerR)
                arcTo(
                    rect = Rect(left, top, left + cornerR * 2f, top + cornerR * 2f),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(right - cornerR, top)
                arcTo(
                    rect = Rect(right - cornerR * 2f, top, right, top + cornerR * 2f),
                    startAngleDegrees = 270f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(right, bottom)
            }

            // Inactive subtle background rail
            drawPath(
                path = railPath,
                color = Color(0xFF273346),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Active neon progress segment along the same U/L arch path
            val measure = PathMeasure()
            measure.setPath(railPath, false)
            val totalLen = measure.length
            val activePath = Path()
            val targetLen = totalLen * clamped
            measure.getSegment(0f, targetLen, activePath, true)

            val neonBrush = Brush.horizontalGradient(
                colors = listOf(startColor, endColor),
                startX = left,
                endX = right
            )

            // Soft outer neon bloom
            drawPath(
                path = activePath,
                brush = Brush.horizontalGradient(
                    colors = listOf(startColor.copy(alpha = 0.28f), endColor.copy(alpha = 0.28f)),
                    startX = left,
                    endX = right
                ),
                style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // Crisp inner core
            drawPath(
                path = activePath,
                brush = neonBrush,
                style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Signature bright tip tick mark at exact progress point
            val tip = measure.getPosition(targetLen)
            val tangent = measure.getTangent(targetLen)
            val perpX = -tangent.y
            val perpY = tangent.x
            val tickHalf = 4.2.dp.toPx()
            drawLine(
                color = endColor,
                start = Offset(tip.x - perpX * tickHalf, tip.y - perpY * tickHalf),
                end = Offset(tip.x + perpX * tickHalf, tip.y + perpY * tickHalf),
                strokeWidth = 2.6.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 18.dp, bottom = 10.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = valueText,
                color = CockpitPalette.TextPrimary,
                fontSize = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = labelText,
                color = CockpitPalette.TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
fun GlassGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    startColor: Color = CockpitPalette.ElectricCyan,
    endColor: Color = CockpitPalette.ElectricBlue,
    contentColor: Color = Color(0xFF001A24)
) {
    val shape = RoundedCornerShape(16.dp)
    val bgBrush = if (enabled) {
        Brush.horizontalGradient(listOf(startColor, endColor))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF283448), Color(0xFF202A3B)))
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            contentColor = contentColor,
            disabledContentColor = CockpitPalette.TextMuted
        ),
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .background(bgBrush, shape)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (enabled) contentColor else CockpitPalette.TextMuted
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun GlassStatusPill(
    text: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(50)
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
        ),
        shape = shape,
        color = Color(0xCC111C30),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = text,
                color = CockpitPalette.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun GoogleColorGIcon(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = this.size.minDimension * 0.21f
        val pad = stroke * 0.55f
        val arcSize = Size(this.size.width - pad * 2f, this.size.height - pad * 2f)
        val topLeft = Offset(pad, pad)

        // Google Blue (right-bottom -> horizontal bar)
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -15f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Google Green (bottom)
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 57f,
            sweepAngle = 92f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Google Yellow (left)
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 149f,
            sweepAngle = 68f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Google Red (top)
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = 217f,
            sweepAngle = 104f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Horizontal crossbar of the 'G'
        val cy = this.size.height / 2f
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(this.size.width * 0.50f, cy),
            end = Offset(this.size.width - pad * 0.8f, cy),
            strokeWidth = stroke * 0.92f,
            cap = StrokeCap.Butt
        )
    }
}

private data class NavDockItem(
    val tab: CockpitBottomTab,
    val label: String,
    val icon: ImageVector,
    val tag: String,
    val badgeCount: Int = 0
)

@Composable
fun FloatingGlassBottomBar(
    selectedTab: CockpitBottomTab,
    activeFaultsCount: Int,
    onSelectTab: (CockpitBottomTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = listOf(
        NavDockItem(CockpitBottomTab.COCKPIT_LIVE, "Cabina", Icons.Rounded.DirectionsCar, "nav_tab_cockpit"),
        NavDockItem(CockpitBottomTab.DIVIDED_DTCS, "Fallas", Icons.Rounded.Build, "nav_tab_dtcs", activeFaultsCount),
        NavDockItem(CockpitBottomTab.USED_CAR_AUDIT, "Auto Usado", Icons.Rounded.Shield, "nav_tab_audit"),
        NavDockItem(CockpitBottomTab.BYOK_AND_VIN, "Ajustes", Icons.Rounded.Settings, "nav_tab_byok")
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = Color(0xEB0B1424),
            border = BorderStroke(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.25f),
                        CockpitPalette.ElectricCyan.copy(alpha = 0.22f),
                        Color.White.copy(alpha = 0.10f)
                    )
                )
            ),
            shadowElevation = 18.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { item ->
                    val selected = selectedTab == item.tab
                    val tint = if (selected) CockpitPalette.ElectricCyan else CockpitPalette.TextSecondary
                    val pillBg = if (selected) CockpitPalette.ElectricCyan.copy(alpha = 0.14f) else Color.Transparent

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(pillBg)
                            .clickable { onSelectTab(item.tab) }
                            .padding(vertical = 7.dp)
                            .testTag(item.tag),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = tint,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (item.badgeCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(CockpitPalette.CautionAmber)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = item.label,
                                color = tint,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
