package com.waymark.meshcore.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.NodeType
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WaymarkCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalWaymarkPalette.current
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = p.surface),
            border = BorderStroke(1.dp, p.border)
        ) {
            Column(modifier = Modifier.padding(14.dp), content = content)
        }
    } else {
        Card(
            modifier = modifier,
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = p.surface),
            border = BorderStroke(1.dp, p.border)
        ) {
            Column(modifier = Modifier.padding(14.dp), content = content)
        }
    }
}

@Composable
fun ConnectionPill(
    state: ConnectionState,
    label: String,
    onClick: () -> Unit
) {
    val p = LocalWaymarkPalette.current
    val dotColor = when (state) {
        ConnectionState.CONNECTED -> p.accent
        ConnectionState.SYNCING, ConnectionState.CONNECTING, ConnectionState.SCANNING -> p.warning
        ConnectionState.DISCONNECTED -> p.danger
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = p.surfaceElevated,
        border = BorderStroke(1.dp, p.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                color = p.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun NodeTypeBadge(nodeType: NodeType) {
    val p = LocalWaymarkPalette.current
    val (bg, fg) = when (nodeType) {
        NodeType.CHAT -> p.accent.copy(alpha = 0.16f) to p.accent
        NodeType.REPEATER -> p.secondary.copy(alpha = 0.18f) to p.secondary
        NodeType.ROOM -> p.warning.copy(alpha = 0.18f) to p.warning
        NodeType.SENSOR -> Color(0xFFA78BFA).copy(alpha = 0.18f) to Color(0xFFA78BFA)
        NodeType.NONE -> p.surfaceElevated to p.textSecondary
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg
    ) {
        Text(
            text = nodeType.label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
    return try {
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (bitMatrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
        bmp
    } catch (_: Exception) {
        null
    }
}

fun formatDistance(meters: Double, imperial: Boolean): String {
    return if (imperial) {
        val feet = meters * 3.28084
        if (feet < 1000) "${feet.toInt()} ft"
        else "%.1f mi".format(meters / 1609.344)
    } else {
        if (meters < 1000) "${meters.toInt()} m"
        else "%.1f km".format(meters / 1000.0)
    }
}

fun formatRelativeTime(timestampSec: Long): String {
    if (timestampSec <= 0L) return "Never"
    val diff = (System.currentTimeMillis() / 1000L) - timestampSec
    return when {
        diff < 60 -> "${diff.coerceAtLeast(0)}s ago"
        diff < 3600 -> "${diff / 60}m ago"
        diff < 86400 -> "${diff / 3600}h ago"
        else -> "${diff / 86400}d ago"
    }
}

fun formatUptime(seconds: Long): String {
    val d = seconds / 86400
    val h = (seconds % 86400) / 3600
    val m = (seconds % 3600) / 60
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m}m"
    }
}

fun formatTimestamp(timestampSec: Long, use24h: Boolean): String {
    val pattern = if (use24h) "HH:mm" else "h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestampSec * 1000L))
}
