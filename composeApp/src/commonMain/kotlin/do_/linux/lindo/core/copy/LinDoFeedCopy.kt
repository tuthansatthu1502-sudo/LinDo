package do_.linux.lindo.core.copy

/**
 * 导航栏、首页话题流、下拉刷新、发现生态页与全局搜索文案枚举
 */
enum class LinDoFeedCopy(original: String, vietnamese: String = original) : LinDoCopyEntry {
    // 主题配色与主导航枚举文案
    THEME_OFFICIAL_GOLD("金", "vàng"),
    THEME_IDEAL_RED("红", "màu đỏ"),
    THEME_GEEK_BLUE("蓝", "màu xanh"),
    THEME_BAMBOO_GREEN("绿", "màu xanh lá cây"),
    THEME_SOFT_PURPLE("紫", "màu tím"),
    THEME_CLEAR_TEAL("青", "màu xanh lá cây"),
    THEME_WARM_ORANGE("橙", "trái cam"),

    TAB_HOME("首页", "Trang chủ"),
    TAB_DISCOVER("发现", "khám phá"),
    TAB_MESSAGES("消息", "tin tức"),
    TAB_PROFILE("我的", "Cá nhân"),
    PUBLISH_NEW_TOPIC_DESC("发布新话题", "Đăng chủ đề mới"),
    DARK_MODE_DESC("深色模式", "chế độ tối"),
    SWITCH_TO_LIGHT_MODE_DESC("切换至浅色模式", "Chuyển sang chế độ ánh sáng"),
    SWITCH_TO_DARK_MODE_DESC("切换至深色模式", "Chuyển sang chế độ tối"),

    // 话题排序与热门周期
    SORT_LATEST("动态", "Hoạt động"),
    SORT_TOP("热门", "phổ biến"),
    SORT_NEW("新帖", "bài đăng mới"),
    SORT_UNREAD("未读", "chưa đọc"),
    SORT_FOLLOW("关注", "Theo dõi"),

    PERIOD_DAILY("今日", "hôm nay"),
    PERIOD_WEEKLY("本周", "tuần này"),
    PERIOD_MONTHLY("本月", "tháng này"),
    PERIOD_YEARLY("今年", "năm nay"),
    PERIOD_ALL("全部", "Tất cả"),

    // 首页信息流与筛选栏
    NOTIFICATIONS_DESC("消息通知", "Thông báo tin nhắn"),
    GLOBAL_SEARCH_DESC("全站搜索", "Tìm kiếm toàn bộ trang web"),
    SEARCH_PLACEHOLDER("搜索话题、标签或用户", "Tìm kiếm chủ đề, thẻ hoặc người dùng"),
    CATEGORY_FILTER_BUTTON("分类", "Phân loại"),
    COLLAPSE_CATEGORY_FILTER_DESC("收起分类筛选", "Đóng bộ lọc danh mục"),
    EXPAND_CATEGORY_FILTER_DESC("展开分类筛选", "Mở rộng bộ lọc danh mục"),
    TAG_FILTER_BUTTON("标签", "Thẻ"),
    BROWSE_BY_TAG_DESC("按标签浏览", "Duyệt theo thẻ"),
    COLLAPSE_TAG_FILTER_DESC("收起标签筛选", "Thu gọn bộ lọc thẻ"),
    EDIT_TAG_FILTER_LABEL("修改或切换标签", "Đổi thẻ"),
    TAG_FILTER_INPUT_PLACEHOLDER("输入或搜索标签名", "Nhập hoặc tìm tên thẻ"),
    TAG_FILTER_SUBMIT("浏览", "Duyệt"),
    CLEAR_TAG_INPUT_DESC("清空输入", "Xóa nội dung nhập"),
    CLEAR_TAG_SHORT("清除筛选", "Xóa bộ lọc"),
    REFRESH_LIST_DESC("刷新列表", "Làm mới danh sách"),
    TOGGLE_FEED_LAYOUT_DESC("切换列表展示形式", "Chuyển đổi định dạng hiển thị danh sách"),
    RESTRICTED_CATEGORY_DESC("受限版块", "Phần bị hạn chế"),
    CLEAR_CATEGORY_FILTER_LABEL("清除分类筛选", "Xóa bộ lọc danh mục"),
    CLEAR_TAG_FILTER_LABEL("清除标签筛选", "Xóa bộ lọc thẻ"),
    NEW_ACTIVITY_BANNER("{0} 条新动态", "{0} bản cập nhật mới"),
    NEW_TOPICS_BANNER("{0} 篇新帖", "{0} bài đăng mới"),
    NEW_UNREAD_BANNER("{0} 条未读更新", "{0} cập nhật chưa đọc"),
    EMPTY_TOPICS("暂无话题", "Chưa có chủ đề"),
    PINNED_BADGE("置顶", "ghim lên trên"),

    // 下拉刷新提示
    PULL_REFRESHING("刷新中", "Làm mới"),
    PULL_RELEASE_TO_REFRESH("松开刷新", "Phát hành làm mới"),
    PULL_DOWN_TO_REFRESH("下拉刷新", "Kéo xuống để làm mới"),
    PULL_UP_TO_DATE("已是最新", "Đã là mới nhất"),

    // 发现页版块、标签与官方生态入口
    SECTION_COMMUNITY_CATEGORIES("社区版块", "Phần cộng đồng"),
    SECTION_POPULAR_TAGS("热门标签", "Thẻ phổ biến"),
    SECTION_OFFICIAL_ECOSYSTEM("官方生态", "Sinh thái chính thức"),
    LOGIN_REQUIRED_BADGE("需登录访问", "Yêu cầu quyền truy cập đăng nhập"),
    EXPAND_SUBCATEGORIES_DESC("展开子版块等级", "Mở rộng cấp độ tiểu mục"),
    SUBCATEGORY_NETDISK_LV_RANGE("网盘/Lv{0}-{1}", "Netdisk/Lv{0}-{1}"),
    SUBCATEGORY_LV_RANGE("Lv{0}-{1}"),
    SUBCATEGORY_LV_SINGLE("Lv{0}"),
    SUBCATEGORY_COUNT_BADGE("{0} 子项", "{0} trẻ em"),

    PORTAL_CONNECT_TITLE("Connect 中心", "Trung tâm kết nối"),
    PORTAL_CONNECT_SUB("保级 / 邮箱 / DeepLX", "Xuống hạng / Email / DeepLX"),
    PORTAL_LEADERBOARD_TITLE("积分与活跃榜", "Điểm và danh sách hoạt động"),
    PORTAL_LEADERBOARD_SUB("全站获赞与活跃排行", "Lượt thích và xếp hạng hoạt động của toàn bộ trang web"),
    PORTAL_BADGES_TITLE("全站徽章墙", "Tường huy hiệu toàn trang web"),
    PORTAL_BADGES_SUB("荣誉徽章与头衔规则", "Huy hiệu danh dự và quy tắc danh hiệu"),
    PORTAL_ABOUT_TITLE("关于与准则", "Giới thiệu và Nguyên tắc"),
    PORTAL_ABOUT_SUB("管理团队 / 统计 / 准则", "Đội ngũ quản lý / Thống kê / Hướng dẫn"),
    PORTAL_CREDIT_TITLE("Credit 积分", "Điểm tín dụng"),
    PORTAL_CREDIT_SUB("积分流转与服务认证", "Chuyển điểm và chứng nhận dịch vụ"),
    PORTAL_CDK_TITLE("CDK 分发", "phân phối CDK"),
    PORTAL_CDK_SUB("社区福利领取与发布", "Thu thập và phát hành phúc lợi cộng đồng"),
    PORTAL_HUB_TITLE("LD Hub"),
    PORTAL_HUB_SUB("生态 AI 与聚合中心", "Trung tâm tổng hợp và AI sinh thái"),
    PORTAL_WIKI_TITLE("社区 Wiki", "Wiki cộng đồng"),
    PORTAL_WIKI_SUB("共建指南与文档库", "Thư viện tài liệu và hướng dẫn đồng xây dựng"),
    PORTAL_IDC_FLARE_TITLE("IDC Flare"),
    PORTAL_IDC_FLARE_SUB("官方云与主机生态站", "Trạm sinh thái máy chủ và đám mây chính thức"),
    PORTAL_LOTTERY_TITLE("Lottery 抽奖", "Xổ số"),
    PORTAL_LOTTERY_SUB("官方楼层开奖工具", "Công cụ xổ số sàn chính thức"),

    // 全局搜索弹窗
    GLOBAL_SEARCH_TITLE("全站搜索", "Tìm kiếm toàn bộ trang web"),
    CLEAR_SEARCH_DESC("清空搜索", "Xóa tìm kiếm"),
    SEARCH_FAILED_RETRY("搜索失败，请重试", "Tìm kiếm không thành công, vui lòng thử lại"),
    SEARCH_SORT_RELEVANCE("相关性", "Mức độ liên quan"),
    SEARCH_SORT_LATEST("最新发帖", "bài viết mới nhất"),
    SEARCH_SORT_LIKES("最多获赞", "Nhiều lượt thích nhất"),
    SEARCH_SORT_VIEWS("最多浏览", "Xem nhiều nhất"),
    HOT_SEARCH_KEYWORDS_TITLE("热门搜索关键词", "Từ khóa tìm kiếm phổ biến"),
    SEARCH_NO_RESULTS("未找到结果，试试其他关键词", "Không tìm thấy kết quả nào, hãy thử từ khóa khác"),
    SEARCH_DISCUSSIONS_COUNT("{0} 条讨论", "{0} cuộc thảo luận"),
    SEARCH_END_TOTAL_COUNT("没有更多了 · 共找到 {0} 条相关结果", "Không còn nữa · Tìm thấy {0} kết quả liên quan");

    override val text = platformCopy(original, vietnamese)

    override fun toString(): String = text
}
