package do_.linux.lindo.core.model
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.network.LindoDiscourseClient

fun isLotteryTopicTags(tags: List<String>): Boolean =
    tags.any { raw ->
        val t = raw.trim()
        t == platformCopy("抽奖", "Xổ số") || t.equals("lottery", ignoreCase = true)
    }

/**
 * Fallback cost extractor from Post #1 HTML/plain text when `data.reply_cost` is 0 or omitted
 * (e.g. guest view) on a topic tagged `抽奖` / `lottery`.
 * Delegates directly to Rust `crates/lindo-core/src/discourse/topic_read.rs`.
 */
fun extractFallbackLotteryReplyCost(tags: List<String>, opPostCookedOrPlain: String?): Int {
    if (!isLotteryTopicTags(tags) || opPostCookedOrPlain.isNullOrBlank()) return 0
    return LindoDiscourseClient.resolveTopicReplyCost(null, tags, opPostCookedOrPlain)
}

fun resolveTopicReplyCost(
    apiReplyCost: Int?,
    tags: List<String>,
    opPostCookedHtml: String?
): Int {
    if (apiReplyCost != null && apiReplyCost > 0) return apiReplyCost
    return extractFallbackLotteryReplyCost(tags, opPostCookedHtml)
}

fun resolveViewerParticipated(
    viewerUsername: String?,
    participantUsernamesWithPosts: Iterable<String>,
    loadedPosts: List<PostItemModel>
): Boolean {
    val viewer = viewerUsername?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    if (participantUsernamesWithPosts.any { it.trim().equals(viewer, ignoreCase = true) }) {
        return true
    }
    return loadedPosts.any { it.username.trim().equals(viewer, ignoreCase = true) }
}

/**
 * Reader bottom reply button label for lottery / `replyCost > 0` topics, or `null` for ordinary topics.
 */
fun resolveLotteryReplyButtonLabel(
    tags: List<String>,
    replyCost: Int,
    viewerParticipated: Boolean
): String? {
    val isLottery = isLotteryTopicTags(tags)
    if (!isLottery && replyCost <= 0) return null
    return when {
        viewerParticipated && replyCost > 0 -> platformCopy("✓ 已参与 · 继续回复 (-$replyCost 点)", "✓ Đã tham gia · Trả lời tiếp (-$replyCost điểm)")
        viewerParticipated -> platformCopy("✓ 已参与 · 继续回复", "✓ Đã tham gia · Trả lời tiếp")
        replyCost > 0 -> platformCopy("回复参与 (-$replyCost 点)", "Trả lời để tham gia (-$replyCost điểm)")
        else -> platformCopy("回复参与抽奖", "Trả lời để tham gia rút thăm")
    }
}

/**
 * One-line notice banner inside the Reply Composer (`action == REPLY`) for lottery / `replyCost > 0` topics.
 */
fun resolveLotteryReplyBannerText(
    tags: List<String>,
    replyCost: Int,
    viewerParticipated: Boolean
): String? {
    val isLottery = isLotteryTopicTags(tags)
    return when {
        replyCost > 0 -> buildString {
            append(platformCopy("🎁 回复本帖将自动消耗 $replyCost 社区点数", "🎁 Trả lời chủ đề này sẽ tự động trừ $replyCost điểm cộng đồng"))
            if (viewerParticipated) append(platformCopy(" · 你已参与过本帖", " · Bạn đã tham gia chủ đề này"))
        }
        isLottery -> buildString {
            append(platformCopy("🎁 抽奖话题 · 回复即可参与楼层抽奖", "🎁 Chủ đề rút thăm · Trả lời để tham gia rút thăm theo tầng"))
            if (viewerParticipated) append(platformCopy(" · ✓ 已参与", " · ✓ Đã tham gia"))
        }
        else -> null
    }
}

/**
 * Post-publish reader toast message for lottery / `replyCost > 0` topics.
 */
fun resolveLotteryPostReplyToast(
    tags: List<String>,
    replyCost: Int
): String? {
    val isLottery = isLotteryTopicTags(tags)
    return when {
        replyCost > 0 -> platformCopy("已回复参与（消耗 $replyCost 社区点数）", "Đã trả lời để tham gia (trừ $replyCost điểm cộng đồng)")
        isLottery -> platformCopy("已回复参与抽奖", "Đã trả lời để tham gia rút thăm")
        else -> null
    }
}
