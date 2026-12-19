package com.viatiq.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.viatiq.app.ui.theme.ViatiqNavy
import com.viatiq.app.ui.theme.ViatiqTealBright

/**
 * Crisp inline vector brand mark for Viátiq — mirrors the adaptive launcher icon.
 */
@Composable
fun ViatiqLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Rounded square gradient backdrop
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(ViatiqNavy, Color(0xFF0E3B52), Color(0xFF0D6B68)),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f)
        )

        // Serrated receipt silhouette
        val left = w * 0.26f
        val right = w * 0.70f
        val top = h * 0.20f
        val bottom = h * 0.78f
        val fold = w * 0.12f
        val r = w * 0.05f

        val receipt = Path().apply {
            moveTo(left + r, top)
            lineTo(right - fold, top)
            lineTo(right, top + fold)
            lineTo(right, bottom)
            // Serrated bottom edge (3 zigzags)
            val teeth = 3
            val segW = (right - left) / teeth
            for (i in teeth - 1 downTo 0) {
                val xMid = left + segW * i + segW / 2f
                val xEnd = left + segW * i
                lineTo(xMid, bottom - h * 0.045f)
                lineTo(xEnd, bottom)
            }
            lineTo(left, top + r)
            quadraticTo(left, top, left + r, top)
            close()
        }
        drawPath(receipt, Color.White)

        // Folded corner flap
        val flap = Path().apply {
            moveTo(right - fold, top)
            lineTo(right, top + fold)
            lineTo(right - fold, top + fold)
            close()
        }
        drawPath(flap, Color(0xFFCBD5E1))

        // Three crisp spreadsheet-inspired lines
        val lineLeft = left + w * 0.09f
        val lineStroke = w * 0.042f
        drawLine(ViatiqNavy, Offset(lineLeft, h * 0.41f), Offset(lineLeft + w * 0.20f, h * 0.41f), lineStroke, StrokeCap.Round)
        drawLine(Color(0xFF0D6B68), Offset(lineLeft, h * 0.51f), Offset(lineLeft + w * 0.26f, h * 0.51f), lineStroke, StrokeCap.Round)
        drawLine(Color(0xFF64748B), Offset(lineLeft, h * 0.61f), Offset(lineLeft + w * 0.17f, h * 0.61f), lineStroke, StrokeCap.Round)

        // Emerald-teal verified checkmark badge
        val badgeCenter = Offset(w * 0.68f, h * 0.68f)
        val badgeR = w * 0.17f
        drawCircle(color = Color(0xFF0E3B52), radius = badgeR + w * 0.032f, center = badgeCenter)
        drawCircle(color = ViatiqTealBright, radius = badgeR, center = badgeCenter)

        val check = Path().apply {
            moveTo(badgeCenter.x - badgeR * 0.42f, badgeCenter.y + badgeR * 0.02f)
            lineTo(badgeCenter.x - badgeR * 0.10f, badgeCenter.y + badgeR * 0.34f)
            lineTo(badgeCenter.x + badgeR * 0.44f, badgeCenter.y - badgeR * 0.28f)
        }
        drawPath(
            path = check,
            color = Color.White,
            style = Stroke(width = w * 0.046f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
