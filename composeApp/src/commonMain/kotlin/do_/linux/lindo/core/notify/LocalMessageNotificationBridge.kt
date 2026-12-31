// @contract
// Owned state:    pending OS-notification click route & thin platform delivery callbacks (policy lives in crates/lindo-core)
// Inputs/Events:  evaluateAndDeliver, reset, publishOpenMessagesRoute, consumeOpenMessagesRoute
// Forbidden:      duplicating unread delta/cooldown/baseline policy in Kotlin
// Log tag:        [notify.local_bridge]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.core.notify
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.NativeLindoCoreBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class LocalNotificationDecision(
    val shouldNotify: Boolean,
    val title: String,
    val body: String,
    val routeTab: String,
    val totalDelta: Int,
    val reason: String,
    val badgeCount: Int = -1,
    val clearAllDelivered: Boolean = false,
    val clearDeliveredSlots: List<String> = emptyList()
)

data class LivePushNotificationMeta(
    val owner: String,
    val id: Long,
    val actor: String,
    val title: String,
    val seq: Long
)

/**
 * Single-track Kotlin facade for `crates/lindo-core`'s `LocalNotificationPolicyState`.
 *
 * All baseline seeding, per-channel delta computation, 1->1 unread notification ID tracking,
 * foreground-surface suppression, coalescing cooldown, and Chinese notification copy live
 * strictly inside `crates/lindo-core/src/stores/local_notify.rs`.
 */
object LocalMessageNotificationBridge {
    val pendingOpenMessagesRouteTab = MutableStateFlow<String?>(null)

    @Volatile
    var onDeliver: ((title: String, body: String, routeTab: String) -> Unit)? = null

    @Volatile
    var onDeliverWithBadge: ((title: String, body: String, routeTab: String, badgeCount: Int) -> Unit)? = null

    @Volatile
    var onSyncBadgeAndClear: ((badgeCount: Int, clearAll: Boolean, clearSlots: List<String>) -> Unit)? = null

    @Volatile
    var onRequestPermissionIfNeeded: (() -> Unit)? = null

    fun normalizeRouteTab(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "pm" -> "pm"
        "chat" -> "chat"
        else -> "notifications"
    }

    fun extractPushNotificationFromMessageBus(
        owner: String,
        payload: JsonElement,
        prev: LivePushNotificationMeta?
    ): LivePushNotificationMeta? {
        val ownerLower = owner.trim().lowercase()
        if (ownerLower.isEmpty()) return null
        val root = payload as? JsonObject ?: return prev?.takeIf { it.owner == ownerLower }
        val rawLastObj = root["last_notification"] as? JsonObject ?: return prev?.takeIf { it.owner == ownerLower }
        val row = (rawLastObj["notification"] as? JsonObject) ?: rawLastObj
        val id = row["id"]?.jsonPrimitive?.longOrNull ?: 0L
        val isRead = row["read"]?.jsonPrimitive?.booleanOrNull
        if (isRead == true) {
            return if (prev != null && prev.owner == ownerLower && prev.id == id) null else prev?.takeIf { it.owner == ownerLower }
        }
        if (isRead != false || id <= 0L) {
            return prev?.takeIf { it.owner == ownerLower }
        }
        val nType = row["notification_type"]?.jsonPrimitive?.intOrNull ?: 0
        val isPm = row["is_private_message"]?.jsonPrimitive?.booleanOrNull == true ||
            row["topic_archetype"]?.jsonPrimitive?.contentOrNull == "private_message" ||
            nType == 6 || nType == 7
        if (isPm) {
            return prev?.takeIf { it.owner == ownerLower }
        }
        val prevSame = prev?.takeIf { it.owner == ownerLower }
        if (prevSame != null && id < prevSame.id) {
            return prevSame
        }
        val dataObj = row["data"] as? JsonObject
        val actor = (
            dataObj?.get("display_username")?.jsonPrimitive?.contentOrNull
                ?: dataObj?.get("original_username")?.jsonPrimitive?.contentOrNull
                ?: row["acting_user_name"]?.jsonPrimitive?.contentOrNull
            ).orEmpty().trim()
        val rawTitle = (
            dataObj?.get("topic_title")?.jsonPrimitive?.contentOrNull
                ?: row["fancy_title"]?.jsonPrimitive?.contentOrNull
            ).orEmpty()
        val plainTitle = rawTitle
            .replace(Regex("<[^>]+>"), "")
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .trim()
        val nextSeq = (prevSame?.seq ?: 0L) + 1L
        return LivePushNotificationMeta(owner = ownerLower, id = id, actor = actor, title = plainTitle, seq = nextSeq)
    }

    fun publishOpenMessagesRoute(rawRouteTab: String?) {
        pendingOpenMessagesRouteTab.value = normalizeRouteTab(rawRouteTab)
    }

    fun consumeOpenMessagesRoute(expected: String? = null): String? {
        val current = pendingOpenMessagesRouteTab.value ?: return null
        if (expected != null && current != expected) return null
        pendingOpenMessagesRouteTab.compareAndSet(current, null)
        return current
    }

    fun evaluateAndDeliver(
        owner: String,
        notifications: Int,
        privateMessages: Int,
        chatUnread: Int,
        appInForeground: Boolean,
        activeSurface: String,
        enabled: Boolean = true,
        forumReady: Boolean = true,
        chatReady: Boolean = true,
        latestNotificationId: Long = 0L,
        latestActor: String = "",
        latestTitle: String = "",
        fromLivePush: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        scope: String = "android"
    ): LocalNotificationDecision? {
        val res = NativeLindoCoreBridge.callSyncObjectOrNull(
            "ug_local_notify_evaluate",
            buildJsonObject {
                put("scope", JsonPrimitive(scope))
                put("owner", JsonPrimitive(owner))
                put("notifications", JsonPrimitive(notifications.coerceAtLeast(0)))
                put("privateMessages", JsonPrimitive(privateMessages.coerceAtLeast(0)))
                put("chatUnread", JsonPrimitive(chatUnread.coerceAtLeast(0)))
                put("appInForeground", JsonPrimitive(appInForeground))
                put("activeSurface", JsonPrimitive(activeSurface))
                put("enabled", JsonPrimitive(enabled))
                put("forumReady", JsonPrimitive(forumReady))
                put("chatReady", JsonPrimitive(chatReady))
                put("latestNotificationId", JsonPrimitive(latestNotificationId.coerceAtLeast(0L)))
                put("latestActor", JsonPrimitive(latestActor))
                put("latestTitle", JsonPrimitive(latestTitle))
                put("fromLivePush", JsonPrimitive(fromLivePush))
                put("nowMs", JsonPrimitive(nowMs.coerceAtLeast(0L)))
            }
        ) ?: return null

        val clearSlots = (res["clearDeliveredSlots"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?: emptyList()
        val decision = LocalNotificationDecision(
            shouldNotify = res["shouldNotify"]?.jsonPrimitive?.booleanOrNull == true,
            title = res["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            body = res["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            routeTab = res["routeTab"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            totalDelta = res["totalDelta"]?.jsonPrimitive?.intOrNull ?: 0,
            reason = res["reason"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            badgeCount = res["badgeCount"]?.jsonPrimitive?.intOrNull ?: -1,
            clearAllDelivered = res["clearAllDelivered"]?.jsonPrimitive?.booleanOrNull == true,
            clearDeliveredSlots = clearSlots
        )
        if (decision.badgeCount >= 0 && (decision.clearAllDelivered || decision.clearDeliveredSlots.isNotEmpty())) {
            onSyncBadgeAndClear?.invoke(
                decision.badgeCount,
                decision.clearAllDelivered,
                decision.clearDeliveredSlots
            )
        }
        if (decision.shouldNotify && decision.body.isNotBlank()) {
            val safeTitle = decision.title.ifBlank { platformCopy("Lindo 消息中心", "Trung tâm tin nhắn Lindo") }
            val safeRoute = normalizeRouteTab(decision.routeTab)
            val deliverWithBadge = onDeliverWithBadge
            if (deliverWithBadge != null) {
                deliverWithBadge.invoke(safeTitle, decision.body, safeRoute, decision.badgeCount.coerceAtLeast(1))
            } else {
                onDeliver?.invoke(safeTitle, decision.body, safeRoute)
            }
        }
        return decision
    }

    fun reset(scope: String = "android") {
        runCatching {
            NativeLindoCoreBridge.callSync(
                "ug_local_notify_reset",
                buildJsonObject { put("scope", JsonPrimitive(scope)) }
            )
        }
        onSyncBadgeAndClear?.invoke(0, true, listOf("notifications", "pm", "chat"))
    }
}
