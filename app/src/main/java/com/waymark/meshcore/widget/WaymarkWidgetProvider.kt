package com.waymark.meshcore.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.waymark.meshcore.WaymarkApplication
import com.waymark.meshcore.MainActivity
import com.waymark.meshcore.R
import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.NodeType
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.ui.components.formatDistance

class WaymarkWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_ADVERT) {
            val repo = (context.applicationContext as? WaymarkApplication)?.repository
            repo?.sendSelfAdvert(flood = true)
            updateAll(context)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val repo = (context.applicationContext as? WaymarkApplication)?.repository
        val state = repo?.connectionState?.value ?: ConnectionState.DISCONNECTED
        val self = repo?.selfInfo?.value
        val batt = repo?.batteryInfo?.value
        val radio = repo?.radioStats?.value
        val unread = repo?.unreadCounts?.value?.values?.sum() ?: 0
        val channels = repo?.channels?.value.orEmpty()
        val messages = repo?.messages?.value.orEmpty()
        val contacts = repo?.contacts?.value.orEmpty()
        val phoneLoc = repo?.phoneLocation?.value
        val imperial = repo?.preferences?.value?.useImperialUnits ?: true

        val statusText = when (state) {
            ConnectionState.CONNECTED -> self?.name ?: "Connected"
            ConnectionState.SYNCING -> "Syncing..."
            ConnectionState.CONNECTING -> "Connecting..."
            else -> "Disconnected"
        }
        val battStr = if (batt != null && batt.millivolts > 0) "${batt.percentage}%" else "—"
        val nfStr = radio?.noiseFloorDbm?.toString() ?: "—"
        val metrics = "Batt $battStr • Floor $nfStr dBm • Unread $unread"

        // Recent messages / active channels
        val activeChannels = channels.filter { !it.isEmpty }.take(3).joinToString("  ") {
            if (it.isPublic) "#Public" else it.name
        }
        val recentMsgs = messages.takeLast(2).reversed().map { m ->
            val chLabel = if (m.conversationId.startsWith("ch:")) {
                val idx = m.conversationId.removePrefix("ch:").toIntOrNull()
                val ch = channels.firstOrNull { it.index == idx }
                if (ch?.isPublic == true) "#Public" else (ch?.name ?: "Ch$idx")
            } else {
                "DM"
            }
            "[$chLabel] ${m.senderName}: ${m.text}"
        }
        val messagesText = buildString {
            if (activeChannels.isNotEmpty()) appendLine(activeChannels)
            if (recentMsgs.isNotEmpty()) {
                append(recentMsgs.joinToString("\n"))
            } else {
                append("No recent messages")
            }
        }

        // Nearby Repeaters & Nodes
        val refLat = phoneLoc?.first ?: (self?.advLat ?: 0.0)
        val refLon = phoneLoc?.second ?: (self?.advLon ?: 0.0)
        val hasRef = refLat != 0.0 || refLon != 0.0

        val nearbyList = contacts.filter { !it.isBlocked }
            .sortedWith(
                compareBy<com.waymark.meshcore.model.Contact> { c ->
                    if (hasRef && c.hasValidLocation) {
                        MeshCoreProtocol.distanceMeters(refLat, refLon, c.latitude, c.longitude)
                    } else {
                        Double.MAX_VALUE
                    }
                }.thenByDescending { it.lastAdvertTimestamp }
            )
            .take(3)
            .map { c ->
                val tag = when (c.nodeType) {
                    NodeType.REPEATER -> "RPT"
                    NodeType.ROOM -> "ROOM"
                    else -> "NODE"
                }
                val dist = if (hasRef && c.hasValidLocation) {
                    formatDistance(MeshCoreProtocol.distanceMeters(refLat, refLon, c.latitude, c.longitude), imperial)
                } else if (c.isFloodPath) "Flood" else "${c.hopCount} hop"
                "[$tag] ${c.name} • $dist"
            }
        val nearbyText = if (nearbyList.isEmpty()) "No nearby nodes heard yet" else nearbyList.joinToString("\n")

        val openPending = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val advertPending = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, WaymarkWidgetProvider::class.java).apply { action = ACTION_ADVERT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        for (id in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.waymark_widget).apply {
                setTextViewText(R.id.widget_status, statusText)
                setTextViewText(R.id.widget_metrics, metrics)
                setTextViewText(R.id.widget_messages, messagesText)
                setTextViewText(R.id.widget_nearby, nearbyText)
                setOnClickPendingIntent(R.id.widget_root, openPending)
                setOnClickPendingIntent(R.id.widget_advert_btn, advertPending)
            }
            appWidgetManager.updateAppWidget(id, views)
        }
    }

    companion object {
        private const val ACTION_ADVERT = "com.waymark.meshcore.WIDGET_ADVERT"

        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, WaymarkWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val intent = Intent(context, WaymarkWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
