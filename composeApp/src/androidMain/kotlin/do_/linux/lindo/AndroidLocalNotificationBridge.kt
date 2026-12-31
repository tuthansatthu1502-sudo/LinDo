// @contract
// Owned state:    none (thin Android NotificationChannel + NotificationCompat delivery adapter)
// Inputs/Events:  install, handleIntent, uninstall
// Forbidden:      duplicating unread delta/cooldown/suppression policy here (delegated to crates/lindo-core)
// Log tag:        [android.local_notify]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo
import do_.linux.lindo.core.copy.platformCopy

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.notify.LocalMessageNotificationBridge
import java.lang.ref.WeakReference

internal object AndroidLocalNotificationBridge {
    private const val LEGACY_CHANNEL_ID = "lindo_messages"
    private const val CHANNEL_ID = "lindo_messages_v2"
    private const val CHANNEL_NAME = platformCopy("消息中心提醒", "Lời nhắc của trung tâm tin nhắn")
    private const val CHANNEL_DESC = platformCopy("社区通知、站内私信与聊天有新消息时的横幅与角标提醒", "Biểu ngữ và lời nhắc huy hiệu cho tin nhắn mới trong thông báo cộng đồng, tin nhắn riêng tư trên trang web và cuộc trò chuyện")
    private const val NOTIF_ID_NOTIFICATIONS = 0x4C440101
    private const val NOTIF_ID_PM = 0x4C440102
    private const val NOTIF_ID_CHAT = 0x4C440103
    private const val REQ_CODE_POST_NOTIFICATIONS = 0x4C44
    private const val PREF_PERMISSION_ASKED = "lindo_local_notif_perm_asked_v1"
    const val EXTRA_OPEN_MESSAGES_ROUTE_TAB = "lindo_open_messages_route_tab"

    @Volatile
    private var activityRef: WeakReference<ComponentActivity>? = null

    private fun notificationIdForSlot(slot: String): Int = when (LocalMessageNotificationBridge.normalizeRouteTab(slot)) {
        "pm" -> NOTIF_ID_PM
        "chat" -> NOTIF_ID_CHAT
        else -> NOTIF_ID_NOTIFICATIONS
    }

    fun clearAllDelivered(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        runCatching {
            manager.cancel(NOTIF_ID_NOTIFICATIONS)
            manager.cancel(NOTIF_ID_PM)
            manager.cancel(NOTIF_ID_CHAT)
        }
    }

    fun clearDeliveredSlots(context: Context, slots: List<String>) {
        if (slots.isEmpty()) return
        val manager = NotificationManagerCompat.from(context)
        runCatching {
            slots.forEach { slot ->
                manager.cancel(notificationIdForSlot(slot))
            }
        }
    }

    fun install(activity: ComponentActivity, prefs: SharedPreferences) {
        val appContext = activity.applicationContext
        activityRef = WeakReference(activity)
        ensureChannel(appContext)

        LocalMessageNotificationBridge.onRequestPermissionIfNeeded = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted && !prefs.getBoolean(PREF_PERMISSION_ASKED, false)) {
                    val host = activityRef?.get()
                    if (host != null && !host.isFinishing && !host.isDestroyed) {
                        prefs.edit().putBoolean(PREF_PERMISSION_ASKED, true).apply()
                        runCatching {
                            ActivityCompat.requestPermissions(
                                host,
                                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                                REQ_CODE_POST_NOTIFICATIONS
                            )
                        }
                    }
                }
            }
        }

        LocalMessageNotificationBridge.onDeliverWithBadge = { title, body, routeTab, badgeCount ->
            postNotification(appContext, title, body, routeTab, badgeCount)
        }

        LocalMessageNotificationBridge.onDeliver = { title, body, routeTab ->
            postNotification(appContext, title, body, routeTab, 1)
        }

        LocalMessageNotificationBridge.onSyncBadgeAndClear = { badgeCount, clearAll, clearSlots ->
            if (clearAll || badgeCount <= 0) {
                clearAllDelivered(appContext)
            } else if (clearSlots.isNotEmpty()) {
                clearDeliveredSlots(appContext, clearSlots)
            }
        }
    }

    fun uninstall(activity: ComponentActivity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            LocalMessageNotificationBridge.onRequestPermissionIfNeeded = null
            LocalMessageNotificationBridge.onDeliverWithBadge = null
            LocalMessageNotificationBridge.onDeliver = null
            LocalMessageNotificationBridge.onSyncBadgeAndClear = null
        }
    }

    fun handleIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        val raw = intent.getStringExtra(EXTRA_OPEN_MESSAGES_ROUTE_TAB)?.trim()
        if (raw.isNullOrEmpty()) return false
        intent.removeExtra(EXTRA_OPEN_MESSAGES_ROUTE_TAB)
        activityRef?.get()?.applicationContext?.let { ctx ->
            clearDeliveredSlots(ctx, listOf(raw))
        }
        LocalMessageNotificationBridge.publishOpenMessagesRoute(raw)
        LinDoDiagnosticLogger.info(
            DiagnosticCategory.SYSTEM,
            "LocalNotify",
            "Opened Messages Center from OS notification (routeTab=$raw)"
        )
        return true
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        // Android locks NotificationChannel importance after first creation; retire legacy
        // IMPORTANCE_DEFAULT channel so users get real heads-up banners on `lindo_messages_v2`.
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = CHANNEL_DESC
            setShowBadge(true)
            enableVibration(true)
        }
        runCatching { manager.createNotificationChannel(channel) }
    }

    private fun postNotification(
        context: Context,
        title: String,
        body: String,
        routeTab: String,
        badgeCount: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel(context)

        val notifId = notificationIdForSlot(routeTab)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_MESSAGES_ROUTE_TAB, routeTab)
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val contentIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            pendingFlags
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lindo_emblem_mono)
            .setContentTitle(title.ifBlank { platformCopy("Lindo 消息中心", "Trung tâm tin nhắn Lindo") })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setNumber(badgeCount.coerceAtLeast(1))
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        runCatching { manager.notify(notifId, notification) }
            .onFailure { err ->
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.SYSTEM,
                    "LocalNotify",
                    "Android local notification post failed: ${err.message}"
                )
            }
    }
}
