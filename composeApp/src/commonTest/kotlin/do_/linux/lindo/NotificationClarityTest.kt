package do_.linux.lindo

import do_.linux.lindo.core.model.UserNotificationItem
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.resolveNotificationCornerBadgeIcon
import do_.linux.lindo.ui.resolveNotificationInlineActionLabel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

class NotificationClarityTest {

    @Test
    fun parsesFollowCustomI18nAndGroupNotificationsWithExplicitSemantics() {
        assertEquals(
            "采纳了你的回答为解决方案",
            LinuxDoRepository.translateNotificationCustomMessage("solved.accepted_notification")
        )
        assertEquals(
            "指派了话题给你",
            LinuxDoRepository.translateNotificationCustomMessage("discourse_assign.assign_notification")
        )
        assertEquals(
            "",
            LinuxDoRepository.translateNotificationCustomMessage("obscure_plugin.unknown_raw_key")
        )
        assertEquals(
            "已通过加入群组「trust_level_3」的申请",
            LinuxDoRepository.formatNotificationGroupSummary(22, "trust_level_3", 0)
        )
        assertEquals(
            "收到 3 条加入群组「moderators」的申请",
            LinuxDoRepository.formatNotificationGroupSummary(23, "moderators", 3)
        )

        val payload = Json.parseToJsonElement(
            """
            {
              "notifications": [
                {
                  "id": 7001,
                  "notification_type": 800,
                  "read": false,
                  "created_at": "2026-12-11T10:00:00Z",
                  "data": { "display_username": "wenjuhe" }
                },
                {
                  "id": 7002,
                  "notification_type": 14,
                  "read": false,
                  "topic_id": 5001,
                  "post_number": 3,
                  "fancy_title": "Tauri 打包问题请教",
                  "created_at": "2026-12-11T09:50:00Z",
                  "data": {
                    "display_username": "op_author",
                    "message": "solved.accepted_notification"
                  }
                },
                {
                  "id": 7003,
                  "notification_type": 22,
                  "read": true,
                  "created_at": "2026-12-11T09:40:00Z",
                  "data": { "group_name": "trust_level_3" }
                },
                {
                  "id": 7004,
                  "notification_type": 14,
                  "read": true,
                  "created_at": "2026-12-11T09:30:00Z",
                  "data": {
                    "display_username": "bot_user",
                    "message": "obscure_plugin.raw_english_key"
                  }
                }
              ]
            }
            """.trimIndent()
        ).jsonObject

        val items = assertNotNull(LinuxDoRepository.parseNotificationItemsFromRoot(payload))
        assertEquals(4, items.size)

        // 1. 800 following: empty title + explicit "关注了你"
        assertEquals("", items[0].title)
        assertEquals("wenjuhe", items[0].actingUsername)
        assertEquals("关注了你", items[0].typeLabel)
        assertEquals(LinDoIcons.User, resolveNotificationCornerBadgeIcon(items[0]))

        // 2. 14 custom solved.accepted_notification: preserves topic title + translates custom action
        assertEquals("Tauri 打包问题请教", items[1].title)
        assertEquals("采纳了你的回答为解决方案", items[1].customActionLabel)
        assertFalse(items[1].excerpt.contains("solved.accepted_notification"))
        assertEquals("采纳了回答", resolveNotificationInlineActionLabel(items[1]))

        // 3. 22 group membership request accepted
        assertEquals("已通过加入群组「trust_level_3」的申请", items[2].title)
        assertEquals("已通过加入群组「trust_level_3」的申请", items[2].typeLabel)

        // 4. Unknown dotted i18n key never leaks raw English key
        assertEquals("", items[3].title)
        assertFalse(items[3].excerpt.contains("obscure_plugin"))
        assertEquals("系统通知", items[3].typeLabel)
    }

    @Test
    fun distinguishesWatchingCategoryFromFollowAndCoversExtendedDiscourseTypes() {
        val watchCategoryPost = UserNotificationItem(
            id = 1,
            notificationType = 36,
            read = false,
            createdAtText = "2h",
            topicId = 8888,
            postNumber = 1,
            title = "想要办一张外币卡",
            actingUsername = "wlz"
        )
        val legacyFollow = UserNotificationItem(
            id = 2,
            notificationType = 36,
            read = false,
            createdAtText = "1h",
            topicId = 0,
            title = "",
            actingUsername = "wenjuhe"
        )

        assertEquals("发布了关注分类的新帖", watchCategoryPost.typeLabel)
        assertEquals("关注分类新帖", resolveNotificationInlineActionLabel(watchCategoryPost))
        assertEquals(LinDoIcons.Bell, resolveNotificationCornerBadgeIcon(watchCategoryPost))

        assertEquals("关注了你", legacyFollow.typeLabel)
        assertEquals(LinDoIcons.User, resolveNotificationCornerBadgeIcon(legacyFollow))

        // Post #1 vs reply #5 likes, replied vs posted, chat watched thread, Q&A comment, suggested edits
        assertEquals(
            "赞了主帖",
            resolveNotificationInlineActionLabel(watchCategoryPost.copy(notificationType = 5, postNumber = 1))
        )
        assertEquals(
            "赞了回复",
            resolveNotificationInlineActionLabel(watchCategoryPost.copy(notificationType = 5, postNumber = 5))
        )
        assertEquals(
            "回复了你",
            resolveNotificationInlineActionLabel(watchCategoryPost.copy(notificationType = 2))
        )
        assertEquals(
            "回复了话题",
            resolveNotificationInlineActionLabel(watchCategoryPost.copy(notificationType = 9))
        )
        assertEquals(
            "关注的聊天串有新消息",
            watchCategoryPost.copy(notificationType = 40, chatChannelId = 12).typeLabel
        )
        assertEquals(
            "评论了问答帖子",
            watchCategoryPost.copy(notificationType = 35).typeLabel
        )
        assertEquals(
            "对你的帖子提出了修改建议",
            watchCategoryPost.copy(notificationType = 44).typeLabel
        )
        assertEquals(
            "采纳了你的帖子修改建议",
            watchCategoryPost.copy(notificationType = 45).typeLabel
        )
    }
}
