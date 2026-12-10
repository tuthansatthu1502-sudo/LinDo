package do_.linux.lindo.core.copy

/**
 * 全局统一文案枚举契约：
 * - 所有面向用户的静态文案与参数化模板均收敛至枚举常量，便于后续集中审校、改写或多语言扩展；
 * - 动态参数采用 `{0}`、`{1}`、`{2}` 占位符，通过 [format] 安全替换，避免 `%` 格式化异常；
 * - 所有实现枚举均覆盖 `override fun toString(): String = text`，防止模板插值误输出枚举常量名。
 */
interface LinDoCopyEntry {
    val text: String

    fun format(vararg args: Any?): String {
        if (args.isEmpty()) return text
        var resolved = text
        args.forEachIndexed { index, value ->
            resolved = resolved.replace("{$index}", value?.toString().orEmpty())
        }
        return resolved
    }
}

/**
 * 全局通用按钮、状态、占位与辅助文案枚举
 */
enum class LinDoCommonCopy(original: String, vietnamese: String = original) : LinDoCopyEntry {
    APP_NAME("Lindo"),
    BRAND_WORD_LIN("Lin"),
    BRAND_WORD_DO("do"),
    LINUX_DO("LINUX DO"),
    LINUX_DO_COMMUNITY_MEMBER("Linux.do 社区成员", "Thành viên cộng đồng Linux.do"),
    SLOGAN_DOT("真诚 · 友善 · 团结 · 专业", "Chân thành · Thân thiện · Đoàn kết · Chuyên nghiệp"),
    SLOGAN_FULL("新的理想型社区 · 真诚、友善、团结、专业", "Cộng đồng lý tưởng mới · Chân thành, thân thiện, đoàn kết và chuyên nghiệp"),
    ABOUT_MOTTO_FULL("真诚、友善、团结、专业，共建你我引以为荣之社区。", "Chân thành, thân thiện, đoàn kết và chuyên nghiệp, chúng ta sẽ xây dựng một cộng đồng mà bạn và tôi tự hào."),
    THIRD_PARTY_CLIENT("LINUX DO 第三方客户端", "Ứng dụng khách bên thứ ba của LINUX DO"),

    LOADING("加载中", "Đang tải"),
    REFRESHING("刷新中", "Làm mới"),
    PROCESSING("处理中", "Đang xử lý"),
    SAVING_ELLIPSIS("保存中…", "Đang lưu…"),
    SETTING_ELLIPSIS("设置中…", "Đang thiết lập…"),
    DELETING_ELLIPSIS("删除中…", "Đang xóa…"),
    GENERATING("生成中", "Đang tạo"),
    SWITCHING("切换中", "Chuyển đổi"),
    SEARCHING("搜索中", "Tìm kiếm"),
    SENDING("正在发送", "Đang gửi"),
    SUBMITTING("提交中", "Đang gửi"),
    UPDATING("更新中", "Đang cập nhật"),
    WITHDRAWING("撤回中", "Đang thu hồi"),

    RETRY("重试", "Thử lại"),
    REFRESH("刷新", "Làm mới"),
    CANCEL("取消", "Hủy"),
    CONFIRM("确定", "Xác nhận"),
    DONE("完成", "Xong"),
    SAVE("保存", "Lưu"),
    DONT_SAVE("不保存", "Không lưu"),
    DELETE("删除", "Xóa"),
    REMOVE("移除", "Xóa"),
    DISCARD("放弃", "Bỏ thay đổi"),
    BACK("返回", "Quay lại"),
    CLOSE("关闭", "Đóng"),
    CLOSE_HINT("关闭提示", "Đóng lời nhắc"),
    CLEAR("清空", "Xóa"),
    CLEAR_SHORT("清除", "Xóa"),
    SEARCH("搜索", "Tìm kiếm"),
    PUBLISH("发布", "xuất bản"),
    SEND("发送", "gửi"),
    EDIT("编辑", "Chỉnh sửa"),
    PREVIEW("预览", "Xem trước"),
    CONTINUE_EDIT("继续编辑", "Tiếp tục chỉnh sửa"),
    INSERT("插入", "Chèn"),
    COPY("复制", "Sao chép"),
    COPIED("已复制", "Đã sao chép"),
    ALL("全部", "Tất cả"),
    LOGIN("登录", "Đăng nhập"),
    GO_LOGIN("去登录", "Đi đến đăng nhập"),
    GO_VERIFY("去验证", "để xác minh"),
    OPEN_WEB_VERIFY("验证并继续", "Xác minh và tiếp tục"),
    BACK_TO_LIST("返回列表", "Quay lại danh sách"),
    SELECTED("已选中", "đã chọn"),
    NOT_SET("未设置", "chưa được đặt"),
    NOT_PROVIDED("未提供", "Không được cung cấp"),
    JUST_NOW("刚刚", "ngay bây giờ"),
    ONE_MINUTE("1m"),
    ZERO_MINUTES("0m"),
    BADGE_OVERFLOW_99("99+"),
    BADGE_OVERFLOW_9("9+"),
    SYSTEM_ACTOR("系统", "hệ thống"),

    EMPTY_CONTENT("暂无内容", "Chưa có nội dung"),
    COMPLETED("已完成", "Đã hoàn thành"),
    NO_MORE("没有更多了", "không còn nữa"),
    LOAD_MORE("加载更多", "tải thêm"),
    NETWORK_ERROR("网络异常", "Mạng bất thường"),
    NETWORK_CONNECTION_ERROR("网络连接异常", "Kết nối mạng bất thường"),
    NETWORK_CONNECTION_FAILED("网络连接失败", "Kết nối mạng không thành công"),
    LOAD_FAILED("加载失败", "Tải không thành công"),
    LOAD_FAILED_TAP_RETRY("加载失败，点击重试", "Tải không thành công, nhấp để thử lại"),
    DELETE_FAILED("删除失败", "Xóa không thành công"),
    SAVE_FAILED_RETRY("保存失败，请稍后重试", "Lưu không thành công, vui lòng thử lại sau"),
    SET_FAILED_RETRY("设置失败，请稍后重试", "Thiết lập không thành công, vui lòng thử lại sau"),

    MASCOT_PREFIX_FULL("零度娘正在", "Lăng Đô Nương ở đây"),
    MASCOT_PREFIX_SHORT("正在", "là"),
    UNREAD("未读", "chưa đọc"),
    READ("已读", "Đọc"),

    UNIT_MINUTES_AGO("{0}m"),
    UNIT_HOURS_AGO("{0}h"),
    UNIT_DAYS_AGO("{0}d"),
    DATE_MONTH_DAY("{0}月{1}日", "{0}Tháng{1}"),
    DATE_YEAR_MONTH("{0}年{1}月", "{1} tháng {0} năm"),
    DURATION_DAYS_HOURS("{0}d {1}h"),
    DURATION_HOURS_MINUTES("{0}h {1}m"),
    DURATION_MINUTES("{0}m"),
    HOURS_TEXT("{0} 小时", "{0} giờ"),
    MINUTES_TEXT("{0} 分钟", "{0} phút"),
    ZERO_MINUTES_TEXT("0 分钟", "0 phút"),
    COUNT_MULTIPLIER("×{0}"),
    PLUS_COUNT("+{0}"),
    AT_USERNAME("@{0}"),
    TOPIC_NUMBER_FALLBACK("话题 #{0}", "Chủ đề #{0}"),
    BADGE_NUMBER_FALLBACK("徽章 #{0}", "Huy hiệu #{0}");

    override val text = platformCopy(original, vietnamese)

    override fun toString(): String = text
}
