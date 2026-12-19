package com.waymark.meshcore.auto

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import com.waymark.meshcore.WaymarkApplication
import com.waymark.meshcore.R
import com.waymark.meshcore.model.MeshMessage

object CarNotificationHelper {
    private const val CHANNEL_ID = "waymark_mesh_messages"
    const val EXTRA_CONV_ID = "conv_id"
    const val KEY_TEXT_REPLY = "key_text_reply"

    fun showIncomingMessage(context: Context, msg: MeshMessage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Mesh Messages",
            NotificationManager.IMPORTANCE_HIGH
        )
        mgr.createNotificationChannel(channel)

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel("Reply via MeshCore")
            .build()

        val replyIntent = Intent(context, MessageReplyReceiver::class.java).apply {
            action = "com.waymark.meshcore.ACTION_REPLY"
            putExtra(EXTRA_CONV_ID, msg.conversationId)
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            msg.conversationId.hashCode(),
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val markReadIntent = Intent(context, MessageReplyReceiver::class.java).apply {
            action = "com.waymark.meshcore.ACTION_MARK_READ"
            putExtra(EXTRA_CONV_ID, msg.conversationId)
        }
        val markReadPendingIntent = PendingIntent.getBroadcast(
            context,
            msg.conversationId.hashCode() + 1,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Reply",
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()

        val readAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_view,
            "Mark as Read",
            markReadPendingIntent
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build()

        val sender = Person.Builder().setName(msg.senderName).build()
        val style = NotificationCompat.MessagingStyle(sender)
            .setConversationTitle(msg.conversationId)
            .addMessage(msg.text, msg.timestampSec * 1000L, sender)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setStyle(style)
            .addAction(replyAction)
            .addAction(readAction)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()

        NotificationManagerCompat.from(context).notify(msg.conversationId.hashCode(), notification)
    }
}

class MessageReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val convId = intent.getStringExtra(CarNotificationHelper.EXTRA_CONV_ID) ?: return
        val repo = (context.applicationContext as WaymarkApplication).repository

        if (intent.action == "com.waymark.meshcore.ACTION_MARK_READ") {
            repo.setActiveConversation(convId)
            repo.setActiveConversation(null)
            return
        }

        val bundle = RemoteInput.getResultsFromIntent(intent) ?: return
        val replyText = bundle.getCharSequence(CarNotificationHelper.KEY_TEXT_REPLY)?.toString() ?: return
        if (convId.startsWith("ch:")) {
            val chIdx = convId.removePrefix("ch:").toIntOrNull() ?: 0
            repo.sendChannelMessage(chIdx, replyText)
        } else if (convId.startsWith("dm:")) {
            val prefix = convId.removePrefix("dm:")
            val contact = repo.contacts.value.firstOrNull { it.publicKeyHex.startsWith(prefix, ignoreCase = true) }
            if (contact != null) {
                repo.sendDirectMessage(contact, replyText)
            }
        }
    }
}
