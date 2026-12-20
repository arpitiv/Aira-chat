package com.aira.radar.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.aira.radar.data.AiraStateBus

class AiraNotificationListener : NotificationListenerService() {

    private val chatPackages = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.instagram.android",
        "com.snapchat.android",
        "org.telegram.messenger"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg !in chatPackages) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() || text.isBlank()) return
        if (title.equals("WhatsApp", ignoreCase = true) || text.contains("new messages", ignoreCase = true)) return

        AiraStateBus.recordIncomingNotification(title, text, sbn.postTime)
    }
}
