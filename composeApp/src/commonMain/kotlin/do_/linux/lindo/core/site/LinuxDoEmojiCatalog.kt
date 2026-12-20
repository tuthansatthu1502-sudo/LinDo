package do_.linux.lindo.core.site

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import do_.linux.lindo.core.copy.platformCopy
import do_.linux.lindo.core.runUiSafeStateWrite
import java.util.concurrent.ConcurrentHashMap

/**
 * 单个官方表情或社区自定义表情包条目
 */
data class LinuxDoEmojiItem(
    val shortcode: String,
    val unicode: String? = null,
    val customUrl: String? = null,
    val group: String = "default",
    val keywordsZh: String = ""
) {
    val markdownCode: String get() = ":${shortcode.lowercase()}:"

    val resolvedImageUrl: String
        get() = if (!customUrl.isNullOrBlank()) {
            LinuxDoSiteRules.resolveUrl(customUrl)
        } else {
            LinuxDoEmojiCatalog.resolveReactionImageUrl(shortcode)
        }
}

/**
 * 表情选择器分组
 *
 * @param id 分组唯一标识
 * @param labelZh 纯净中文分组名称（不含任何统一星星前缀）
 * @param items 分组内的表情条目列表
 * @param iconKey 官方分类图标或品牌 Logo 标识（如 `feishu`、`bilibili`、`tieba`、`smileys`、`people`、`animals`、`food` 等）
 * @param iconUnicode 标准分类对应的独立代表性 Emoji（如 😀、👋、🐻、🍔、✈️、⚽、💡、🔣、🏁）
 * @param iconUrl 自定义表情包的代表性图标 URL
 */
data class LinuxDoEmojiGroup(
    val id: String,
    val labelZh: String,
    val items: List<LinuxDoEmojiItem>,
    val iconKey: String = id,
    val iconUnicode: String? = null,
    val iconUrl: String? = null
)

/**
 * Linux.do 官方表情包与 Discourse Reactions 统一注册表 (`LinuxDoEmojiCatalog`)
 *
 * 1. 对齐 Linux.do 官方开启的楼层表情表态 (`discourse-reactions`)；
 * 2. 支持从 `https://linux.do/emojis.json` 动态同步站点全量自定义表情包（如飞书、贴吧、B站、小黄脸等分组）；
 * 3. 提供 150+ 标准 Discourse / Twemoji Shortcode 双向映射，彻底消除未知表情被误显示为红心 `❤️` 或裸露 `:shortcode:` 的问题。
 */
object LinuxDoEmojiCatalog {

    /**
     * Linux.do 官方楼层快捷表态集合（严格对齐站点 `discourse_reactions_enabled_reactions` 白名单）
     */
    val officialReactions: List<LinuxDoEmojiItem> = listOf(
        LinuxDoEmojiItem("heart", "❤️", keywordsZh = "爱心 点赞 喜欢 心心 tim thích yêu"),
        LinuxDoEmojiItem("+1", "👍", keywordsZh = "赞 赞同 大拇指 强 like đồng ý ngón cái đỉnh"),
        LinuxDoEmojiItem("laughing", "😆", keywordsZh = "大笑 哈哈 笑死 cười lớn haha"),
        LinuxDoEmojiItem("open_mouth", "😮", keywordsZh = "惊讶 哇 卧槽 吃惊 ngạc nhiên wow sốc"),
        LinuxDoEmojiItem("clap", "👏", keywordsZh = "鼓掌 啪啪 好棒 vỗ tay hay quá"),
        LinuxDoEmojiItem("confetti_ball", "🎊", keywordsZh = "庆祝 撒花 恭喜 礼花 ăn mừng chúc mừng pháo hoa"),
        LinuxDoEmojiItem("hugs", "🤗", keywordsZh = "抱抱 拥抱 贴贴 安慰 ôm an ủi"),
        LinuxDoEmojiItem("distorted_face", "🫠", keywordsZh = "融化 裂开 麻了 扭曲 tan chảy vỡ tim tê liệt méo"),
        LinuxDoEmojiItem("tieba_087", null, keywordsZh = "贴吧 滑稽 狗头 tieba hài hước đầu chó"),
        LinuxDoEmojiItem("bili_057", null, keywordsZh = "B站 小电视 赞 bilibili tivi like")
    )

    /**
     * 小火箭 Boost (`discourse-boosts`) 一键快捷助力短语（表情 + 16 字内短评）
     */
    val quickBoostPresets: List<Pair<String, String>> = listOf(
        "✋ 俺也一样" to "✋ 俺也一样",
        "🚀 前排支持" to "🚀 前排支持",
        "🎉 感谢分享" to "🎉 感谢分享",
        "🔥 太强了" to "🔥 太强了",
        "❤️ 学到了" to "❤️ 学到了",
        "🫡 瑞思拜" to "🫡 瑞思拜",
        "🤣 笑死" to "🤣 笑死",
        "🫠 破防了" to "🫠 破防了"
    )

    private val dynamicCustomUrls = ConcurrentHashMap<String, String>()
    private val catalogLock = Any()

    @Volatile
    private var dynamicServerGroups: List<LinuxDoEmojiGroup> = emptyList()

    @Volatile
    private var dynamicEnabledReactions: List<LinuxDoEmojiItem>? = null

    var catalogVersion by mutableIntStateOf(0)
        private set

    /**
     * 当前生效的楼层表态白名单：优先采用站点 `siteSettings.discourse_reactions_enabled_reactions` 动态列表，
     * 未同步前兜底使用 `officialReactions`，确保绝不会把非白名单发帖表情（如 `lark_016`）误发给 `discourse-reactions` 触发 422。
     */
    val activeReactions: List<LinuxDoEmojiItem>
        get() = dynamicEnabledReactions ?: officialReactions

    fun updateEnabledReactions(
        rawEnabledReactions: String?,
        reactionForLike: String? = "heart"
    ) {
        val rawList = rawEnabledReactions
            ?.split('|')
            ?.map { it.trim().removeSurrounding(":") }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        if (rawList.isEmpty()) return
        val likeId = reactionForLike?.trim()?.removeSurrounding(":")?.takeIf { it.isNotEmpty() } ?: "heart"
        val orderedIds = mutableListOf<String>()
        val seenLower = HashSet<String>()
        fun addUnique(id: String) {
            if (seenLower.add(id.lowercase())) {
                orderedIds.add(id)
            }
        }
        addUnique(likeId)
        rawList.forEach(::addUnique)
        val officialByKey = officialReactions.associateBy { it.shortcode.lowercase() }
        val built = orderedIds.map { id ->
            val key = id.lowercase()
            officialByKey[key] ?: LinuxDoEmojiItem(
                shortcode = id,
                unicode = shortcodeToUnicode(id),
                customUrl = dynamicCustomUrls[key],
                keywordsZh = id
            )
        }
        synchronized(catalogLock) {
            if (dynamicEnabledReactions?.map { it.shortcode } != built.map { it.shortcode }) {
                dynamicEnabledReactions = built
                runUiSafeStateWrite {
                    catalogVersion++
                }
            }
        }
    }

    fun resetEnabledReactionsForTesting() {
        synchronized(catalogLock) {
            dynamicEnabledReactions = null
            runUiSafeStateWrite {
                catalogVersion++
            }
        }
    }

    fun hasSyncedServerEmojis(): Boolean = dynamicServerGroups.isNotEmpty()

    fun registerSingleEmojiUrl(shortcode: String, rawUrl: String) {
        val cleanName = shortcode.trim().removeSurrounding(":").lowercase()
        val cleanUrl = rawUrl.trim()
        if (cleanName.isNotEmpty() && cleanUrl.isNotEmpty()) {
            val resolved = LinuxDoSiteRules.resolveUrl(cleanUrl)
            val prev = dynamicCustomUrls.put(cleanName, resolved)
            if (prev != resolved) {
                synchronized(catalogLock) {
                    runUiSafeStateWrite {
                        catalogVersion++
                    }
                }
            }
        }
    }

    private data class GroupMetaSpec(
        val labelZh: String,
        val iconKey: String,
        val iconUnicode: String? = null,
        val isBrandPack: Boolean = false
    )

    private fun resolveGroupMeta(rawKey: String): GroupMetaSpec {
        val clean = rawKey.removePrefix("✨").trim()
        val key = clean.lowercase().replace('-', '_').replace(' ', '_')
        return when {
            key == "smileys_&_emotion" || key == "smileys_&_people" || key == "smileys" || clean == "笑脸" ->
                GroupMetaSpec(platformCopy("笑脸", "Mặt cười"), "smileys", "😀")
            key == "people_&_body" || key == "gestures" || clean == "人物与手势" ->
                GroupMetaSpec(platformCopy("人物与手势", "Người & cử chỉ"), "people", "👋")
            key == "animals_&_nature" || key == "animals" || clean == "动物与自然" ->
                GroupMetaSpec(platformCopy("动物与自然", "Động vật & thiên nhiên"), "animals", "🐻")
            key == "food_&_drink" || key == "food" || clean == "食物与饮品" ->
                GroupMetaSpec(platformCopy("食物与饮品", "Đồ ăn & thức uống"), "food", "🍔")
            key == "travel_&_places" || key == "travel" || clean == "旅行与地点" ->
                GroupMetaSpec(platformCopy("旅行与地点", "Du lịch & địa điểm"), "travel", "✈️")
            key == "activities" || clean == "活动" ->
                GroupMetaSpec(platformCopy("活动", "Hoạt động"), "activities", "⚽")
            key == "objects" || key == "geek_celebration" || clean == "物品" ->
                GroupMetaSpec(platformCopy("物品", "Đồ vật"), "objects", "💡")
            key == "symbols" || clean == "符号" ->
                GroupMetaSpec(platformCopy("符号", "Ký hiệu"), "symbols", "🔣")
            key == "flags" || clean == "旗帜" ->
                GroupMetaSpec(platformCopy("旗帜", "Cờ"), "flags", "🏁")
            key.contains("feishu") || key.contains("lark") || clean.contains("飞书") ->
                GroupMetaSpec(platformCopy("飞书", "Feishu"), "feishu", null, isBrandPack = true)
            key.contains("bili") || clean.contains("B站", ignoreCase = true) || clean.contains("小电视") || clean.contains("哔哩哔哩") ->
                GroupMetaSpec(platformCopy("B站", "Bilibili"), "bilibili", null, isBrandPack = true)
            key.contains("tieba") || clean.contains("贴吧") || clean.contains("滑稽") ->
                GroupMetaSpec(platformCopy("贴吧", "Tieba"), "tieba", null, isBrandPack = true)
            key == "qq" || clean.contains("小黄脸") || clean.contains("QQ", ignoreCase = true) ->
                GroupMetaSpec(platformCopy("小黄脸", "QQ"), "qq", null, isBrandPack = true)
            key.contains("coolapk") || clean.contains("酷安") ->
                GroupMetaSpec(platformCopy("酷安", "Coolapk"), "coolapk", null, isBrandPack = true)
            key.contains("weibo") || clean.contains("微博") ->
                GroupMetaSpec(platformCopy("微博", "Weibo"), "weibo", null, isBrandPack = true)
            key.contains("xhs") || key.contains("xiaohongshu") || clean.contains("小红书") ->
                GroupMetaSpec(platformCopy("小红书", "Xiaohongshu"), "xhs", null, isBrandPack = true)
            key.contains("acfun") || clean.contains("AC娘", ignoreCase = true) ->
                GroupMetaSpec(platformCopy("AC娘", "AcFun"), "acfun", null, isBrandPack = true)
            key.contains("menhera") || clean.contains("胡桃") ->
                GroupMetaSpec(platformCopy("七濑胡桃", "Menhera"), "menhera", null, isBrandPack = true)
            key.contains("doraemon") || clean.contains("哆啦") ->
                GroupMetaSpec(platformCopy("哆啦A梦", "Doraemon"), "doraemon", null, isBrandPack = true)
            key.contains("aru") || clean.contains("阿鲁") ->
                GroupMetaSpec(platformCopy("阿鲁", "Aru"), "aru", null, isBrandPack = true)
            key.contains("onion") || clean.contains("洋葱") ->
                GroupMetaSpec(platformCopy("洋葱头", "Onion"), "onion", null, isBrandPack = true)
            key.contains("blob") || clean.contains("果冻") ->
                GroupMetaSpec(platformCopy("果冻Blob", "Blob"), "blob", null, isBrandPack = true)
            key == "default" || key == "ungrouped" ->
                GroupMetaSpec(platformCopy("社区精选", "Tuyển chọn cộng đồng"), "custom_pack", "🎭", isBrandPack = true)
            else ->
                GroupMetaSpec(clean, "custom_$key", null, isBrandPack = true)
        }
    }

    /**
     * 注册来自 `https://linux.do/emojis.json` 的站点自定义表情包分组
     */
    fun registerDynamicServerEmojis(rawGroups: Map<String, List<Pair<String, String>>>) {
        if (rawGroups.isEmpty()) return
        val groups = linkedMapOf<GroupMetaSpec, MutableList<LinuxDoEmojiItem>>()
        val seen = mutableSetOf<String>()
        for ((groupKey, entries) in rawGroups) {
            val group = resolveGroupMeta(groupKey.trim())
            for ((rawName, rawUrl) in entries) {
                val name = rawName.trim().removeSurrounding(":")
                val url = rawUrl.trim()
                val key = name.lowercase()
                if (name.isEmpty() || url.isEmpty() || !seen.add(key)) continue
                val pack = when (key.substringBefore('_', "")) {
                    "lark", "feishu" -> resolveGroupMeta("feishu")
                    "bili", "bilibili" -> resolveGroupMeta("bilibili")
                    "tieba" -> resolveGroupMeta("tieba")
                    "qq" -> resolveGroupMeta("qq")
                    else -> group
                }
                val fullUrl = LinuxDoSiteRules.resolveUrl(url)
                dynamicCustomUrls[key] = fullUrl
                groups.getOrPut(pack) { mutableListOf() }.add(
                    LinuxDoEmojiItem(name, builtInShortcodeToUnicode[key], fullUrl,
                        group = pack.labelZh, keywordsZh = "${pack.labelZh} ${pack.iconKey} $name")
                )
            }
        }
        val combined = groups.entries.sortedBy { (group, _) ->
            when (group.iconKey) {
                "feishu" -> 0
                "bilibili" -> 1
                else -> if (group.isBrandPack) 2 else 3
            }
        }.map { (group, items) ->
            LinuxDoEmojiGroup(
                id = "server_${group.iconKey}", labelZh = group.labelZh, items = items,
                iconKey = group.iconKey, iconUnicode = group.iconUnicode,
                iconUrl = if (group.isBrandPack) items.first().resolvedImageUrl else null
            )
        }
        synchronized(catalogLock) {
            if (combined.isNotEmpty()) {
                dynamicServerGroups = combined
            }
            runUiSafeStateWrite {
                catalogVersion++
            }
        }
    }

    /**
     * 内置社区热梗与常用表情组
     */
    private val communityMemeEmojis: List<LinuxDoEmojiItem> = listOf(
        LinuxDoEmojiItem("distorted_face", "🫠", keywordsZh = "融化 裂开 麻了 扭曲 tan chảy vỡ tim tê liệt méo"),
        LinuxDoEmojiItem("saluting_face", "🫡", keywordsZh = "致敬 敬礼 收到 chào kính chào đã nhận"),
        LinuxDoEmojiItem("holding_back_tears", "🥹", keywordsZh = "感动 强忍泪水 破防 cảm động rưng rưng nước mắt"),
        LinuxDoEmojiItem("peeking_eye", "🫣", keywordsZh = "偷看 捂脸看 害羞 nhìn trộm che mặt ngại"),
        LinuxDoEmojiItem("face_with_diagonal_mouth", "🫤", keywordsZh = "撇嘴 无语 难评 bĩu môi cạn lời khó nói"),
        LinuxDoEmojiItem("dotted_line_face", "🫥", keywordsZh = "隐身 消失 透明人 tàng hình biến mất vô hình"),
        LinuxDoEmojiItem("shaking_face", "🫨", keywordsZh = "瞳孔地震 震惊 晃动 chấn động sốc rung"),
        LinuxDoEmojiItem("clown_face", "🤡", keywordsZh = "小丑 竟是我自己 chú hề hóa ra là tôi"),
        LinuxDoEmojiItem("nerd_face", "🤓", keywordsZh = "书呆子 懂王 眼镜 mọt sách biết tuốt kính"),
        LinuxDoEmojiItem("face_with_monocle", "🧐", keywordsZh = "端详 细品 审视 soi xét ngẫm nghĩ"),
        LinuxDoEmojiItem("sunglasses", "😎", keywordsZh = "墨镜 酷 装逼 大佬 kính râm ngầu cool đại ca"),
        LinuxDoEmojiItem("smirk", "😏", keywordsZh = "滑稽 坏笑 邪魅 狗头 hài hước cười nham hiểm đầu chó"),
        LinuxDoEmojiItem("upside_down_face", "🙃", keywordsZh = "倒脸 呵呵 微笑面对 lộn ngược ha ha cười trừ"),
        LinuxDoEmojiItem("roll_eyes", "🙄", keywordsZh = "翻白眼 无语 呵呵 đảo mắt cạn lời"),
        LinuxDoEmojiItem("sweat_smile", "😅", keywordsZh = "流汗黄豆 尴尬 汗 cười toát mồ hôi ngượng"),
        LinuxDoEmojiItem("pleading_face", "🥺", keywordsZh = "可怜 求求 委屈 球球了 đáng thương năn nỉ tủi thân"),
        LinuxDoEmojiItem("exploding_head", "🤯", keywordsZh = "头脑风暴 炸裂 脑洞 nổ não bùng nổ ý tưởng"),
        LinuxDoEmojiItem("scream", "😱", keywordsZh = "尖叫 惊恐 天呐 hét hoảng sợ trời ơi"),
        LinuxDoEmojiItem("rage", "😡", keywordsZh = "愤怒 气死 红温 tức giận điên tiết"),
        LinuxDoEmojiItem("skull", "💀", keywordsZh = "骷髅 笑死 寄 凉了 đầu lâu cười chết toang"),
        LinuxDoEmojiItem("ghost", "👻", keywordsZh = "幽灵 鬼 溜了 ma bỏ chạy"),
        LinuxDoEmojiItem("lemon", "🍋", keywordsZh = "柠檬 酸了 慕了 我酸了 chanh ghen tị"),
        LinuxDoEmojiItem("pill", "💊", keywordsZh = "药丸 吃药 要完 thuốc uống thuốc toang"),
        LinuxDoEmojiItem("dog", "🐶", keywordsZh = "狗头 保命 汪 đầu chó giữ mạng gâu"),
        LinuxDoEmojiItem("cat", "🐱", keywordsZh = "猫猫 喵 摸鱼 mèo meo lười"),
        LinuxDoEmojiItem("fox_face", "🦊", keywordsZh = "狐狸 狡猾 cáo gian xảo"),
        LinuxDoEmojiItem("whale", "🐳", keywordsZh = "鲸鱼 Docker 大户 cá voi Docker đại gia"),
        LinuxDoEmojiItem("penguin", "🐧", keywordsZh = "企鹅 Linux 腾讯 chim cánh cụt Linux Tencent"),
        LinuxDoEmojiItem("bug", "🐛", keywordsZh = "虫子 漏洞 Bug sâu lỗi Bug"),
        LinuxDoEmojiItem("unicorn", "🦄", keywordsZh = "独角兽 稀有 kỳ lân hiếm"),
        LinuxDoEmojiItem("trollface", "😏", keywordsZh = "滑稽 逗你玩 troll trêu"),
        LinuxDoEmojiItem("poop", "💩", keywordsZh = "便便 屎山代码 phân code rác")
    )

    /**
     * 笑脸与情绪标准组
     */
    private val smileyEmojis: List<LinuxDoEmojiItem> = listOf(
        LinuxDoEmojiItem("grinning", "😀", keywordsZh = "笑脸 开心 mặt cười vui"),
        LinuxDoEmojiItem("smile", "😄", keywordsZh = "微笑 高兴 mỉm cười vui vẻ"),
        LinuxDoEmojiItem("grin", "😁", keywordsZh = "露齿笑 嘻嘻 cười nhe răng hihi"),
        LinuxDoEmojiItem("laughing", "😆", keywordsZh = "大笑 哈哈 cười lớn haha"),
        LinuxDoEmojiItem("sweat_smile", "😅", keywordsZh = "流汗 尴尬笑 toát mồ hôi cười ngượng"),
        LinuxDoEmojiItem("joy", "😂", keywordsZh = "笑哭 喜极而泣 cười ra nước mắt"),
        LinuxDoEmojiItem("rofl", "🤣", keywordsZh = "笑得打滚 笑死 cười lăn lộn cười chết"),
        LinuxDoEmojiItem("blush", "😊", keywordsZh = "脸红 羞涩 微笑 đỏ mặt e thẹn mỉm cười"),
        LinuxDoEmojiItem("innocent", "😇", keywordsZh = "天使 乖巧 无辜 thiên thần ngoan vô tội"),
        LinuxDoEmojiItem("slightly_smiling_face", "🙂", keywordsZh = "呵呵 微微笑 ha ha cười nhẹ"),
        LinuxDoEmojiItem("wink", "😉", keywordsZh = "眨眼 懂的都懂 nháy mắt hiểu ý"),
        LinuxDoEmojiItem("relieved", "😌", keywordsZh = "舒心 松一口气 nhẹ nhõm thở phào"),
        LinuxDoEmojiItem("heart_eyes", "😍", keywordsZh = "花痴 喜欢 爱了 mắt tim thích yêu"),
        LinuxDoEmojiItem("smiling_face_with_three_hearts", "🥰", keywordsZh = "喜爱 幸福 贴贴 yêu thương hạnh phúc"),
        LinuxDoEmojiItem("kissing_heart", "😘", keywordsZh = "飞吻 么么哒 hôn gió chụt"),
        LinuxDoEmojiItem("yum", "😋", keywordsZh = "好吃 美味 馋 ngon thèm"),
        LinuxDoEmojiItem("stuck_out_tongue_winking_eye", "😜", keywordsZh = "吐舌 调皮 略略略 lè lưỡi tinh nghịch"),
        LinuxDoEmojiItem("zany_face", "🤪", keywordsZh = "滑稽 搞怪 疯了 điên khùng nhây"),
        LinuxDoEmojiItem("star_struck", "🤩", keywordsZh = "星星眼 崇拜 惊艳 mắt sao ngưỡng mộ choáng ngợp"),
        LinuxDoEmojiItem("partying_face", "🥳", keywordsZh = "派对 庆祝 好耶 tiệc ăn mừng tuyệt"),
        LinuxDoEmojiItem("smirk", "😏", keywordsZh = "得意 坏笑 đắc ý cười nham hiểm"),
        LinuxDoEmojiItem("unamused", "😒", keywordsZh = "不屑 嫌弃 khinh chê"),
        LinuxDoEmojiItem("disappointed", "😞", keywordsZh = "失望 难过 thất vọng buồn"),
        LinuxDoEmojiItem("pensive", "😔", keywordsZh = "叹气 忧郁 thở dài u sầu"),
        LinuxDoEmojiItem("worried", "😟", keywordsZh = "担心 忧虑 lo lắng"),
        LinuxDoEmojiItem("confused", "😕", keywordsZh = "困惑 迷茫 bối rối hoang mang"),
        LinuxDoEmojiItem("persevere", "😣", keywordsZh = "痛苦 煎熬 đau khổ khổ sở"),
        LinuxDoEmojiItem("tired_face", "😫", keywordsZh = "心累 疲惫 抓狂 mệt mỏi kiệt sức"),
        LinuxDoEmojiItem("weary", "😩", keywordsZh = "太难了 叹气 khó quá thở dài"),
        LinuxDoEmojiItem("cry", "😢", keywordsZh = "流泪 哭泣 伤心 rơi nước mắt khóc buồn"),
        LinuxDoEmojiItem("sob", "😭", keywordsZh = "痛哭 泪崩 呜呜 khóc to nức nở hu hu"),
        LinuxDoEmojiItem("triumph", "😤", keywordsZh = "傲娇 哼 努力 kiêu hừ cố gắng"),
        LinuxDoEmojiItem("flushed", "😳", keywordsZh = "脸红 发呆 惊呆 đỏ mặt ngẩn người sững sờ"),
        LinuxDoEmojiItem("fearful", "😨", keywordsZh = "害怕 恐惧 sợ hãi"),
        LinuxDoEmojiItem("cold_sweat", "😰", keywordsZh = "冷汗 慌了 đổ mồ hôi lạnh hoảng"),
        LinuxDoEmojiItem("thinking", "🤔", keywordsZh = "思考 琢磨 suy nghĩ ngẫm"),
        LinuxDoEmojiItem("shushing_face", "🤫", keywordsZh = "嘘 保密 低调 suỵt bí mật"),
        LinuxDoEmojiItem("hand_over_mouth", "🤭", keywordsZh = "捂嘴笑 偷笑 che miệng cười khúc khích"),
        LinuxDoEmojiItem("yawning_face", "🥱", keywordsZh = "哈欠 困了 无聊 ngáp buồn ngủ chán"),
        LinuxDoEmojiItem("sleeping", "😴", keywordsZh = "睡觉 晚安 ngủ chúc ngủ ngon"),
        LinuxDoEmojiItem("drooling_face", "🤤", keywordsZh = "流口水 馋了 chảy nước miếng thèm"),
        LinuxDoEmojiItem("mask", "😷", keywordsZh = "口罩 生病 闭嘴 khẩu trang ốm im lặng"),
        LinuxDoEmojiItem("thermometer_face", "🤒", keywordsZh = "发烧 感冒 sốt cảm"),
        LinuxDoEmojiItem("dizzy_face", "😵", keywordsZh = "晕 眩晕 懵了 chóng mặt choáng"),
        LinuxDoEmojiItem("zipper_mouth_face", "🤐", keywordsZh = "闭嘴 封口 im miệng kéo khóa"),
        LinuxDoEmojiItem("woozy_face", "🥴", keywordsZh = "微醺 晕乎乎 say chuếnh choáng"),
        LinuxDoEmojiItem("nauseated_face", "🤢", keywordsZh = "恶心 吐了 buồn nôn ghê"),
        LinuxDoEmojiItem("vomiting_face", "🤮", keywordsZh = "呕吐 难受 nôn khó chịu")
    )

    /**
     * 手势与互动标准组
     */
    private val gestureEmojis: List<LinuxDoEmojiItem> = listOf(
        LinuxDoEmojiItem("+1", "👍", keywordsZh = "点赞 大拇指 牛 like ngón cái đỉnh"),
        LinuxDoEmojiItem("-1", "👎", keywordsZh = "踩 差评 反对 dislike chê phản đối"),
        LinuxDoEmojiItem("clap", "👏", keywordsZh = "鼓掌 叫好 vỗ tay hoan hô"),
        LinuxDoEmojiItem("pray", "🙏", keywordsZh = "感谢 拜托 合十 cảm ơn nhờ chắp tay"),
        LinuxDoEmojiItem("hugs", "🤗", keywordsZh = "抱抱 拥抱 ôm"),
        LinuxDoEmojiItem("ok_hand", "👌", keywordsZh = "OK 没问题 搞定 OK được xong"),
        LinuxDoEmojiItem("v", "✌️", keywordsZh = "胜利 耶 比心 chiến thắng yeah"),
        LinuxDoEmojiItem("crossed_fingers", "🤞", keywordsZh = "祈祷 祝好运 cầu may chúc may mắn"),
        LinuxDoEmojiItem("love_you_gesture", "🤟", keywordsZh = "爱你 摇滚 yêu bạn rock"),
        LinuxDoEmojiItem("call_me_hand", "🤙", keywordsZh = "666 打电话 六 666 gọi điện"),
        LinuxDoEmojiItem("muscle", "💪", keywordsZh = "加油 肌肉 力量 强 cố lên cơ bắp sức mạnh"),
        LinuxDoEmojiItem("wave", "👋", keywordsZh = "挥手 你好 再见 vẫy tay xin chào tạm biệt"),
        LinuxDoEmojiItem("raised_hands", "🙌", keywordsZh = "举双手 欢呼 万岁 giơ hai tay hoan hô"),
        LinuxDoEmojiItem("handshake", "🤝", keywordsZh = "握手 合作 成交 bắt tay hợp tác chốt"),
        LinuxDoEmojiItem("fist", "✊", keywordsZh = "拳头 坚持 加油 nắm đấm kiên trì cố lên"),
        LinuxDoEmojiItem("punch", "👊", keywordsZh = "出拳 碰拳 铁拳 đấm cụng tay"),
        LinuxDoEmojiItem("point_up", "☝️", keywordsZh = "楼上 第一 重点 ở trên số một trọng điểm"),
        LinuxDoEmojiItem("point_down", "👇", keywordsZh = "楼下 往下看 ở dưới nhìn xuống"),
        LinuxDoEmojiItem("point_left", "👈", keywordsZh = "左边 指 bên trái chỉ"),
        LinuxDoEmojiItem("point_right", "👉", keywordsZh = "右边 看这里 bên phải nhìn đây"),
        LinuxDoEmojiItem("eyes", "👀", keywordsZh = "眼睛 围观 看看 mắt hóng xem"),
        LinuxDoEmojiItem("brain", "🧠", keywordsZh = "大脑 智商 脑子 não trí tuệ"),
        LinuxDoEmojiItem("writing_hand", "✍️", keywordsZh = "记录 记笔记 写 ghi chép viết"),
        LinuxDoEmojiItem("selfie", "🤳", keywordsZh = "自拍 手机 tự sướng điện thoại"),
        LinuxDoEmojiItem("man_bowing", "🙇", keywordsZh = "鞠躬 道歉 感谢 cúi chào xin lỗi cảm ơn"),
        LinuxDoEmojiItem("person_shrugging", "🤷", keywordsZh = "摊手 无奈 不知道 nhún vai bó tay không biết"),
        LinuxDoEmojiItem("person_facepalming", "🤦", keywordsZh = "捂脸 没眼看 che mặt hết nói")
    )

    /**
     * 极客、技术与庆典标准组
     */
    private val geekAndCelebrationEmojis: List<LinuxDoEmojiItem> = listOf(
        LinuxDoEmojiItem("rocket", "🚀", keywordsZh = "火箭 起飞 发布 冲 tên lửa cất cánh phát hành xông lên"),
        LinuxDoEmojiItem("fire", "🔥", keywordsZh = "火 热门 爆款 lửa hot nổi"),
        LinuxDoEmojiItem("tada", "🎉", keywordsZh = "礼花 庆祝 恭喜 开奖 pháo hoa ăn mừng chúc mừng mở thưởng"),
        LinuxDoEmojiItem("confetti_ball", "🎊", keywordsZh = "彩球 撒花 庆典 bóng màu tung hoa lễ"),
        LinuxDoEmojiItem("sparkles", "✨", keywordsZh = "闪耀 星星 AI 灵感 lấp lánh ngôi sao AI cảm hứng"),
        LinuxDoEmojiItem("100", "💯", keywordsZh = "满分 一百分 完美 điểm tối đa hoàn hảo"),
        LinuxDoEmojiItem("trophy", "🏆", keywordsZh = "奖杯 冠军 第一名 cúp vô địch hạng nhất"),
        LinuxDoEmojiItem("crown", "👑", keywordsZh = "皇冠 始皇 大佬 vương miện đại ca"),
        LinuxDoEmojiItem("gem", "💎", keywordsZh = "钻石 宝石 珍贵 kim cương đá quý quý giá"),
        LinuxDoEmojiItem("bulb", "💡", keywordsZh = "灯泡 灵感 想法 点子 bóng đèn cảm hứng ý tưởng"),
        LinuxDoEmojiItem("gear", "⚙️", keywordsZh = "齿轮 设置 配置 调优 bánh răng cài đặt cấu hình tinh chỉnh"),
        LinuxDoEmojiItem("hammer_and_wrench", "🛠️", keywordsZh = "工具 维护 施工 开发 công cụ bảo trì thi công phát triển"),
        LinuxDoEmojiItem("shield", "🛡️", keywordsZh = "盾牌 安全 防护 khiên an toàn bảo vệ"),
        LinuxDoEmojiItem("lock", "🔒", keywordsZh = "锁 加密 锁定 khóa mã hóa"),
        LinuxDoEmojiItem("key", "🔑", keywordsZh = "钥匙 密钥 Token 激活码 chìa khóa khóa bí mật Token mã kích hoạt"),
        LinuxDoEmojiItem("computer", "💻", keywordsZh = "电脑 笔记本 写代码 máy tính laptop code"),
        LinuxDoEmojiItem("keyboard", "⌨️", keywordsZh = "键盘 码字 程序员 bàn phím gõ lập trình viên"),
        LinuxDoEmojiItem("mobile_phone", "📱", keywordsZh = "手机 移动端 App điện thoại di động App"),
        LinuxDoEmojiItem("robot", "🤖", keywordsZh = "机器人 AI 智能体 Bot robot AI agent Bot"),
        LinuxDoEmojiItem("gift", "🎁", keywordsZh = "礼物 福利 抽奖 羊毛 quà phúc lợi rút thăm"),
        LinuxDoEmojiItem("moneybag", "💰", keywordsZh = "钱袋 积分 发财 氪金 túi tiền điểm phát tài nạp"),
        LinuxDoEmojiItem("chart_with_upwards_trend", "📈", keywordsZh = "上涨 暴涨 股票 遥遥领先 tăng giá tăng mạnh cổ phiếu dẫn đầu"),
        LinuxDoEmojiItem("chart_with_downwards_trend", "📉", keywordsZh = "下跌 暴跌 亏麻了 giảm giá rớt mạnh lỗ"),
        LinuxDoEmojiItem("coffee", "☕", keywordsZh = "咖啡 摸鱼 早安 Java cà phê lười chào buổi sáng Java"),
        LinuxDoEmojiItem("beer", "🍺", keywordsZh = "啤酒 干杯 庆祝 bia cạn ly ăn mừng"),
        LinuxDoEmojiItem("beers", "🍻", keywordsZh = "碰杯 干杯 兄弟 cụng ly anh em"),
        LinuxDoEmojiItem("popcorn", "🍿", keywordsZh = "爆米花 吃瓜 看戏 前排 bỏng ngô hóng chuyện xem kịch hàng đầu"),
        LinuxDoEmojiItem("watermelon", "🍉", keywordsZh = "西瓜 吃瓜 围观 dưa hấu hóng chuyện"),
        LinuxDoEmojiItem("apple", "🍎", keywordsZh = "红苹果 Apple 苹果 táo đỏ Apple táo"),
        LinuxDoEmojiItem("green_apple", "🍏", keywordsZh = "青苹果 táo xanh"),
        LinuxDoEmojiItem("warning", "⚠️", keywordsZh = "警告 注意 风险 cảnh báo chú ý rủi ro"),
        LinuxDoEmojiItem("white_check_mark", "✅", keywordsZh = "通过 完成 对勾 已解决 đạt hoàn thành dấu tích đã giải quyết"),
        LinuxDoEmojiItem("x", "❌", keywordsZh = "错误 取消 失败 叉 lỗi hủy thất bại dấu x")
    )

    private val builtInShortcodeToUnicode: Map<String, String> by lazy {
        val map = LinkedHashMap<String, String>()
        (officialReactions + communityMemeEmojis + smileyEmojis + gestureEmojis + geekAndCelebrationEmojis).forEach { item ->
            if (!item.unicode.isNullOrBlank()) {
                map[item.shortcode.lowercase()] = item.unicode
            }
        }
        // 补充常见别名
        map["red_heart"] = "❤️"
        map["love"] = "❤️"
        map["thumbsup"] = "👍"
        map["thumbs_up"] = "👍"
        map["thumb_up"] = "👍"
        map["thumbsdown"] = "👎"
        map["thumbs_down"] = "👎"
        map["party_popper"] = "🎉"
        map["flame"] = "🔥"
        map["hugging"] = "🤗"
        map["hugging_face"] = "🤗"
        map["kissing_face_with_closed_eyes"] = "😚"
        map["kissing_closed_eyes"] = "😚"
        map["kissing_face_with_smiling_eyes"] = "😙"
        map["kissing_smiling_eyes"] = "😙"
        map["kissing"] = "😗"
        map["thinking_face"] = "🤔"
        map["folded_hands"] = "🙏"
        map["melting_face"] = "🫠"
        map["star"] = "⭐"
        map["boom"] = "💥"
        map["collision"] = "💥"
        map["zap"] = "⚡"
        map["question"] = "❓"
        map["exclamation"] = "❗"
        map["heavy_check_mark"] = "✔️"
        map["check_mark_button"] = "✅"
        map["cross_mark"] = "❌"
        map
    }

    private val toneSuffix = Regex(":t([2-6])$")
    private val toneBases = setOf(
        "👍", "👎", "👏", "🙏", "👌", "✌", "🤞", "🤟", "🤙", "💪", "👋", "🙌", "🤝",
        "✊", "👊", "☝", "👇", "👈", "👉", "✍", "🤳", "🙇", "🤷", "🤦"
    )

    /**
     * 将任意 `:shortcode:` 或 `reactionId` 转换为 Unicode Emoji（若为纯自定义图片表情则返回 null）
     */
    fun shortcodeToUnicode(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val key = raw.trim().removeSurrounding(":").lowercase()
        builtInShortcodeToUnicode[key]?.let { return it }
        val tone = toneSuffix.find(key) ?: return null
        val base = builtInShortcodeToUnicode[key.substring(0, tone.range.first)]?.removeSuffix("\uFE0F")
            ?.takeIf { it in toneBases } ?: return null
        return base + String(Character.toChars(0x1F3FB + tone.groupValues[1].toInt() - 2))
    }

    /**
     * 解析任意表情或 Reaction ID 的官方图片 URL（优先使用 `/emojis.json` 同步的自定义 URL，否则回退至官方 Twemoji 地址，兼容 `:t2`~`:t6` 肤色后缀）
     */
    fun resolveReactionImageUrl(reactionIdOrShortcode: String): String {
        val clean = reactionIdOrShortcode.trim().removeSurrounding(":")
        val lower = clean.lowercase()
        dynamicCustomUrls[lower]?.let { return it }
        val toneMatch = Regex("^([a-z0-9_+-]+):t([2-6])$").matchEntire(lower)
        if (toneMatch != null) {
            val rawBase = toneMatch.groupValues[1]
            val tone = toneMatch.groupValues[2]
            val baseFile = when (rawBase) {
                "+1", "thumbsup", "thumb_up" -> "+1"
                "-1", "thumbsdown" -> "-1"
                else -> rawBase
            }
            return "https://linux.do/images/emoji/twemoji/$baseFile/$tone.png?v=12"
        }
        val normalizedFile = when (lower) {
            "+1", "thumbsup", "thumb_up" -> "+1"
            "-1", "thumbsdown" -> "-1"
            else -> lower
        }
        return "https://linux.do/images/emoji/twemoji/$normalizedFile.png?v=12"
    }

    private val customEmojiPackPrefixes = listOf(
        "feishu_",
        "lark_",
        "bili_",
        "bilibili_",
        "tieba_",
        "qq_",
        "coolapk_",
        "weibo_",
        "xhs_",
        "acfun_",
        "ac_",
        "menhera_",
        "doraemon_",
        "aru_",
        "onion_",
        "blob_",
        "linuxdo_"
    )

    /**
     * 判断某个 reactionId 是否属于站点自定义图片表情（如 `bili_*`、`tieba_*`、`feishu_*` 等）
     */
    fun isCustomImageEmoji(reactionIdOrShortcode: String): Boolean {
        val clean = reactionIdOrShortcode.trim().removeSurrounding(":").lowercase()
        if (clean.isEmpty()) return false
        return dynamicCustomUrls.containsKey(clean) ||
            customEmojiPackPrefixes.any { clean.startsWith(it) }
    }

    private val animalAndNatureEmojis: List<LinuxDoEmojiItem> = listOf(
        LinuxDoEmojiItem("dog", "🐶", keywordsZh = "狗 汪 狗头 chó gâu đầu chó"),
        LinuxDoEmojiItem("cat", "🐱", keywordsZh = "猫 喵 猫猫 mèo meo"),
        LinuxDoEmojiItem("fox_face", "🦊", keywordsZh = "狐狸 cáo"),
        LinuxDoEmojiItem("bear", "🐻", keywordsZh = "熊 小熊 gấu"),
        LinuxDoEmojiItem("panda_face", "🐼", keywordsZh = "熊猫 国宝 gấu trúc"),
        LinuxDoEmojiItem("tiger", "🐯", keywordsZh = "老虎 hổ"),
        LinuxDoEmojiItem("lion", "🦁", keywordsZh = "狮子 sư tử"),
        LinuxDoEmojiItem("rabbit", "🐰", keywordsZh = "兔子 兔兔 thỏ"),
        LinuxDoEmojiItem("penguin", "🐧", keywordsZh = "企鹅 Linux chim cánh cụt Linux"),
        LinuxDoEmojiItem("whale", "🐳", keywordsZh = "鲸鱼 Docker cá voi Docker"),
        LinuxDoEmojiItem("unicorn", "🦄", keywordsZh = "独角兽 kỳ lân"),
        LinuxDoEmojiItem("bug", "🐛", keywordsZh = "虫子 漏洞 Bug sâu lỗi Bug"),
        LinuxDoEmojiItem("seedling", "🌱", keywordsZh = "幼苗 新手 成长 mầm non người mới phát triển"),
        LinuxDoEmojiItem("four_leaf_clover", "🍀", keywordsZh = "四叶草 幸运 cỏ bốn lá may mắn")
    )

    private val foodAndDrinkEmojis: List<LinuxDoEmojiItem> = listOf(
        LinuxDoEmojiItem("coffee", "☕", keywordsZh = "咖啡 早安 Java cà phê chào buổi sáng Java"),
        LinuxDoEmojiItem("beer", "🍺", keywordsZh = "啤酒 干杯 bia cạn ly"),
        LinuxDoEmojiItem("beers", "🍻", keywordsZh = "碰杯 庆祝 cụng ly ăn mừng"),
        LinuxDoEmojiItem("popcorn", "🍿", keywordsZh = "爆米花 吃瓜 看戏 bỏng ngô hóng chuyện xem kịch"),
        LinuxDoEmojiItem("watermelon", "🍉", keywordsZh = "西瓜 吃瓜 围观 dưa hấu hóng chuyện"),
        LinuxDoEmojiItem("lemon", "🍋", keywordsZh = "柠檬 酸了 chanh ghen tị"),
        LinuxDoEmojiItem("apple", "🍎", keywordsZh = "苹果 Apple táo Apple"),
        LinuxDoEmojiItem("hamburger", "🍔", keywordsZh = "汉堡 美食 hamburger đồ ăn"),
        LinuxDoEmojiItem("pizza", "🍕", keywordsZh = "披萨 pizza"),
        LinuxDoEmojiItem("cake", "🍰", keywordsZh = "蛋糕 生日 庆祝 bánh kem sinh nhật ăn mừng"),
        LinuxDoEmojiItem("tea", "🍵", keywordsZh = "茶 喝茶 养生 trà uống trà dưỡng sinh"),
        LinuxDoEmojiItem("pill", "💊", keywordsZh = "药丸 吃药 thuốc uống thuốc")
    )

    /**
     * 获取编辑器表情面板的全部分组（包含动态同步的站点自定义表情包）
     */
    fun getPickerGroups(): List<LinuxDoEmojiGroup> {
        val baseFirst = LinuxDoEmojiGroup(
            id = "official_reactions",
            labelZh = platformCopy("官方表态", "Biểu cảm chính thức"),
            items = activeReactions,
            iconKey = "official_reactions",
            iconUnicode = "❤️"
        )
        val builtInFallbacks = listOf(
            LinuxDoEmojiGroup(
                id = "smileys",
                labelZh = platformCopy("笑脸", "Mặt cười"),
                items = smileyEmojis,
                iconKey = "smileys",
                iconUnicode = "😀"
            ),
            LinuxDoEmojiGroup(
                id = "gestures",
                labelZh = platformCopy("人物与手势", "Người & cử chỉ"),
                items = gestureEmojis,
                iconKey = "people",
                iconUnicode = "👋"
            ),
            LinuxDoEmojiGroup(
                id = "animals",
                labelZh = platformCopy("动物与自然", "Động vật & thiên nhiên"),
                items = animalAndNatureEmojis,
                iconKey = "animals",
                iconUnicode = "🐻"
            ),
            LinuxDoEmojiGroup(
                id = "food",
                labelZh = platformCopy("食物与饮品", "Đồ ăn & thức uống"),
                items = foodAndDrinkEmojis,
                iconKey = "food",
                iconUnicode = "🍔"
            ),
            LinuxDoEmojiGroup(
                id = "geek_celebration",
                labelZh = platformCopy("物品与庆典", "Đồ vật & lễ hội"),
                items = geekAndCelebrationEmojis,
                iconKey = "objects",
                iconUnicode = "💡"
            ),
            LinuxDoEmojiGroup(
                id = "community_memes",
                labelZh = platformCopy("社区热梗", "Meme cộng đồng"),
                items = communityMemeEmojis,
                iconKey = "memes",
                iconUnicode = "🫠"
            )
        )
        val serverIconKeys = dynamicServerGroups.map { it.iconKey }.toSet()
        val nonOverlappingFallbacks = builtInFallbacks.filterNot { it.iconKey in serverIconKeys }
        return listOf(baseFirst) + dynamicServerGroups + nonOverlappingFallbacks
    }

    /**
     * 按关键词（中文或英文 Shortcode）跨分组搜索表情
     */
    fun searchEmojis(query: String): List<LinuxDoEmojiItem> {
        val q = query.trim().lowercase().removeSurrounding(":")
        if (q.isEmpty()) return officialReactions + communityMemeEmojis
        return getPickerGroups()
            .flatMap { it.items }
            .filter { item ->
                item.shortcode.lowercase().contains(q) ||
                    item.keywordsZh.lowercase().contains(q) ||
                    item.unicode == q
            }
            .distinctBy { it.shortcode.lowercase() }
    }
}
