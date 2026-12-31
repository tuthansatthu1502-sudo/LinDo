package do_.linux.lindo.core.copy

/**
 * 导航栏、首页话题流、下拉刷新、发现生态页与全局搜索文案枚举
 */
enum class LinDoFeedCopy(original: String, vietnamese: String = original) : LinDoCopyEntry {
    // 主题配色与主导航枚举文案
    THEME_OFFICIAL_GOLD("金", "Vàng"),
    THEME_IDEAL_RED("红", "Đỏ"),
    THEME_GEEK_BLUE("蓝", "Xanh lam"),
    THEME_BAMBOO_GREEN("绿", "Xanh lá"),
    THEME_SOFT_PURPLE("紫", "Tím"),
    THEME_CLEAR_TEAL("青", "Xanh ngọc"),
    THEME_WARM_ORANGE("橙", "Cam"),

    TAB_HOME("首页", "Trang chủ"),
    TAB_DISCOVER("发现", "Khám phá"),
    TAB_MESSAGES("消息", "Tin nhắn"),
    TAB_PROFILE("我的", "Cá nhân"),
    PUBLISH_NEW_TOPIC_DESC("发布新话题", "Đăng chủ đề mới"),
    DARK_MODE_DESC("深色模式", "Chế độ tối"),
    SWITCH_TO_LIGHT_MODE_DESC("切换至浅色模式", "Chuyển sang chế độ sáng"),
    SWITCH_TO_DARK_MODE_DESC("切换至深色模式", "Chuyển sang chế độ tối"),

    // 话题排序与热门周期
    SORT_LATEST("动态", "Hoạt động"),
    SORT_HOT("热门", "Nổi bật"),
    SORT_TOP("排行榜", "Bảng xếp hạng"),
    SORT_NEW("新帖", "Bài mới"),
    SORT_UNREAD("未读", "Chưa đọc"),
    SORT_FOLLOW("关注", "Theo dõi"),

    PERIOD_DAILY("今日", "Hôm nay"),
    PERIOD_WEEKLY("本周", "Tuần này"),
    PERIOD_MONTHLY("本月", "Tháng này"),
    PERIOD_QUARTERLY("本季", "Quý này"),
    PERIOD_YEARLY("今年", "Năm nay"),
    PERIOD_ALL("全部", "Tất cả"),
    PERIOD_CUSTOM("自定义", "Tùy chỉnh"),

    // 首页信息流与筛选栏
    NOTIFICATIONS_DESC("消息通知", "Thông báo"),
    GLOBAL_SEARCH_DESC("全站搜索", "Tìm kiếm toàn trang"),
    SEARCH_PLACEHOLDER("搜索话题、标签或用户", "Tìm kiếm chủ đề, thẻ hoặc người dùng"),
    CATEGORY_FILTER_BUTTON("分类", "Danh mục"),
    COLLAPSE_CATEGORY_FILTER_DESC("收起分类筛选", "Thu gọn bộ lọc danh mục"),
    EXPAND_CATEGORY_FILTER_DESC("展开分类筛选", "Mở rộng bộ lọc danh mục"),
    TAG_FILTER_BUTTON("标签", "Thẻ"),
    BROWSE_BY_TAG_DESC("按标签浏览", "Duyệt theo thẻ"),
    COLLAPSE_TAG_FILTER_DESC("收起标签筛选", "Thu gọn bộ lọc thẻ"),
    EDIT_TAG_FILTER_LABEL("修改或切换标签", "Đổi thẻ"),
    TAG_FILTER_INPUT_PLACEHOLDER("输入或搜索标签名", "Nhập hoặc tìm tên thẻ"),
    TAG_FILTER_SUBMIT("浏览", "Duyệt"),
    TAG_FILTER_POPULAR_HEADING("当前与热门标签", "Thẻ hiện tại và phổ biến"),
    TAG_FILTER_MATCHED_HEADING("匹配标签", "Thẻ phù hợp"),
    TAG_FILTER_EMPTY_HINT("按回车或点击「浏览」直接查看 #{0}", "Nhấn Enter hoặc «Duyệt» để xem ngay #{0}"),
    CLEAR_TAG_INPUT_DESC("清空输入", "Xóa nội dung nhập"),
    CLEAR_TAG_SHORT("清除筛选", "Xóa bộ lọc"),
    REFRESH_LIST_DESC("刷新列表", "Làm mới danh sách"),
    TOGGLE_FEED_LAYOUT_DESC("切换列表展示形式", "Đổi kiểu hiển thị danh sách"),
    RESTRICTED_CATEGORY_DESC("受限版块", "Danh mục hạn chế"),
    CLEAR_CATEGORY_FILTER_LABEL("清除分类筛选", "Xóa bộ lọc danh mục"),
    CLEAR_TAG_FILTER_LABEL("清除标签筛选", "Xóa bộ lọc thẻ"),
    NEW_ACTIVITY_BANNER("{0} 条新动态", "{0} cập nhật mới"),
    NEW_CREATED_TOPICS_BANNER("{0} 篇新主题", "{0} chủ đề mới"),
    NEW_TOPICS_BANNER("{0} 篇新帖", "{0} bài đăng mới"),
    NEW_UNREAD_BANNER("{0} 条未读更新", "{0} cập nhật chưa đọc"),
    EMPTY_TOPICS("暂无话题", "Chưa có chủ đề"),
    PINNED_BADGE("置顶", "Đã ghim"),

    // 下拉刷新提示
    PULL_REFRESHING("刷新中", "Đang làm mới"),
    PULL_RELEASE_TO_REFRESH("松开刷新", "Thả để làm mới"),
    PULL_DOWN_TO_REFRESH("下拉刷新", "Kéo xuống để làm mới"),
    PULL_UP_TO_DATE("已是最新", "Đã là mới nhất"),

    // 发现页版块、标签与官方生态入口
    SECTION_COMMUNITY_CATEGORIES("社区版块", "Danh mục cộng đồng"),
    SECTION_POPULAR_TAGS("热门标签", "Thẻ phổ biến"),
    SECTION_OFFICIAL_ECOSYSTEM("官方生态", "Hệ sinh thái chính thức"),
    LOGIN_REQUIRED_BADGE("需登录访问", "Cần đăng nhập"),
    EXPAND_SUBCATEGORIES_DESC("展开子版块等级", "Mở rộng cấp danh mục con"),
    SUBCATEGORY_NETDISK_LV_RANGE("网盘/Lv{0}-{1}", "Lưu trữ đám mây/Lv{0}-{1}"),
    SUBCATEGORY_LV_RANGE("Lv{0}-{1}"),
    SUBCATEGORY_LV_SINGLE("Lv{0}"),
    SUBCATEGORY_COUNT_BADGE("{0} 子项", "{0} mục con"),

    PORTAL_CONNECT_TITLE("Connect 中心", "Trung tâm Connect"),
    PORTAL_CONNECT_SUB("信任等级 / 邮箱 / DeepLX", "Cấp tín nhiệm / Email / DeepLX"),
    PORTAL_LEADERBOARD_TITLE("积分与活跃榜", "Điểm và bảng hoạt động"),
    PORTAL_LEADERBOARD_SUB("全站获赞与活跃排行", "Xếp hạng lượt thích và hoạt động toàn trang"),
    PORTAL_BADGES_TITLE("全站徽章墙", "Tường huy hiệu toàn trang"),
    PORTAL_BADGES_SUB("荣誉徽章与头衔规则", "Huy hiệu danh dự và quy tắc danh hiệu"),
    PORTAL_ABOUT_TITLE("关于与准则", "Giới thiệu và nguyên tắc"),
    PORTAL_ABOUT_SUB("管理团队 / 统计 / 准则", "Đội ngũ quản lý / Thống kê / Nguyên tắc"),
    PORTAL_CREDIT_TITLE("Credit 积分", "Điểm Credit"),
    PORTAL_CREDIT_SUB("积分流转与服务认证", "Chuyển điểm và xác thực dịch vụ"),
    PORTAL_CDK_TITLE("CDK 分发", "Phát CDK"),
    PORTAL_CDK_SUB("社区福利领取与发布", "Nhận và đăng phúc lợi cộng đồng"),
    PORTAL_HUB_TITLE("LD Hub"),
    PORTAL_HUB_SUB("生态 AI 与聚合中心", "Trung tâm AI và tổng hợp của hệ sinh thái"),
    PORTAL_WIKI_TITLE("社区 Wiki", "Wiki cộng đồng"),
    PORTAL_WIKI_SUB("共建指南与文档库", "Hướng dẫn và kho tài liệu cùng xây dựng"),
    PORTAL_IDC_FLARE_TITLE("IDC Flare"),
    PORTAL_IDC_FLARE_SUB("官方云与主机生态站", "Trang hệ sinh thái đám mây và máy chủ chính thức"),
    PORTAL_LOTTERY_TITLE("Lottery 抽奖", "Rút thăm"),
    PORTAL_LOTTERY_SUB("官方楼层开奖工具", "Công cụ rút thăm theo tầng chính thức"),

    // 全局搜索弹窗
    GLOBAL_SEARCH_TITLE("全站搜索", "Tìm kiếm toàn trang"),
    CLEAR_SEARCH_DESC("清空搜索", "Xóa tìm kiếm"),
    SEARCH_FAILED_RETRY("搜索失败，请重试", "Tìm kiếm thất bại, vui lòng thử lại"),
    SEARCH_SORT_RELEVANCE("相关性", "Mức độ liên quan"),
    SEARCH_SORT_LATEST("最新发帖", "Mới nhất"),
    SEARCH_SORT_LIKES("最多获赞", "Nhiều lượt thích nhất"),
    SEARCH_SORT_VIEWS("最多浏览", "Xem nhiều nhất"),
    HOT_SEARCH_KEYWORDS_TITLE("热门搜索关键词", "Từ khóa tìm kiếm phổ biến"),
    SEARCH_NO_RESULTS("未找到结果，试试其他关键词", "Không có kết quả, hãy thử từ khóa khác"),
    SEARCH_DISCUSSIONS_COUNT("{0} 条讨论", "{0} thảo luận"),
    SEARCH_END_TOTAL_COUNT("没有更多了 · 共找到 {0} 条相关结果", "Đã hết · Tìm thấy {0} kết quả liên quan");

    override val text = platformCopy(original, vietnamese)
    override fun toString(): String = text
}
