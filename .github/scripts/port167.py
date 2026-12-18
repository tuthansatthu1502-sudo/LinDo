import re, subprocess, sys
from pathlib import Path

BASE = '195279f956bd37d79af179c838b55c86ca6c759b'
UPSTREAM_165 = '7f279ca55ec3319a4e8869cd266147bdf57c3bf9'
unmerged_file = sys.argv[1] if len(sys.argv) > 1 else '/tmp/unmerged.txt'

def sh(*a):
    r = subprocess.run(a, text=True, capture_output=True)
    if r.returncode != 0:
        raise SystemExit(f'cmd failed {a}: {r.stderr}')
    return r.stdout

base_files = sh('git', 'ls-tree', '-r', '--name-only', BASE, 'composeApp/src').splitlines()
enum_map, wrap_map = {}, {}
for p in base_files:
    if not p.endswith('.kt'):
        continue
    s = sh('git', 'show', f'{BASE}:{p}')
    if '/core/copy/LinDo' in p and p.endswith('Copy.kt'):
        for m in re.finditer(r'^\s*[A-Z][A-Z0-9_]+\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"', s, re.M):
            enum_map[m.group(1)] = m.group(2)
    for m in re.finditer(r'platformCopy\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)', s):
        wrap_map[m.group(1)] = m.group(2)
print(f'dict: enum={len(enum_map)} wrap={len(wrap_map)}')

NEW_ENUM = {
    '排行榜': 'Bảng xếp hạng',
    '已归档': 'Đã lưu trữ',
    '导出诊断日志': 'Xuất nhật ký chẩn đoán',
}
enum_map.update(NEW_ENUM)

U = 'composeApp/src/commonMain/kotlin/do_/linux/lindo/'
FILE_WRAP = {
 U + 'ui/CommunityCustomization.kt': {
  'Lindo 默认': 'Mặc định Lindo',
  '温润白瓷浅色与沉静深蓝黑夜色（默认）': 'Trắng sứ dịu nhẹ ban ngày và xanh đêm sâu lắng (mặc định)',
  '官方网页版': 'Bản web chính thức',
  '严格对标 Linux.do 官网亮白与柔和炭灰阶（不死黑、不刺眼）': 'Theo sát tông trắng sáng và xám than dịu của Linux.do (không đen gắt, không chói mắt)',
  '柔和深灰': 'Xám đậm dịu',
  '低眩光温和蓝灰层级（对标 GitHub Dark Dimmed 长时间护眼阅读）': 'Phân tầng xanh xám dịu, chống chói (theo GitHub Dark Dimmed, tốt cho đọc lâu)',
  '显示具体发帖时间': 'Hiển thị thời gian đăng cụ thể',
  '将「3 小时前」这类相对时间改为本地具体日期与分钟（如 12-17 03:20），方便核对精确时间线。': 'Đổi thời gian tương đối như "3 giờ trước" thành ngày giờ địa phương cụ thể (vd 12-17 03:20) để đối chiếu mốc thời gian.',
  '界面过渡与头像动效': 'Hiệu ứng chuyển cảnh và ảnh đại diện',
  '轻量主题下已关闭': 'Đã tắt trong giao diện nhẹ',
  '开启页面切换过渡动画，并在浏览停留时展示动态头像与等级光环；轻量主题下会自动关闭以减少资源消耗。': 'Bật hiệu ứng chuyển trang và hiển thị ảnh đại diện động, vòng hào quang cấp độ khi dừng lại; tự tắt ở giao diện nhẹ để tiết kiệm tài nguyên.',
  '隐藏看板娘形象': 'Ẩn linh vật',
  '轻量主题已联动': 'Đi kèm giao diện nhẹ',
  '隐藏导航栏、空白页与加载提示中的零度娘插画，让界面保持简洁素净，适合办公等低调场景。': 'Ẩn minh họa linh vật ở thanh điều hướng, trang trống và màn hình tải để giao diện gọn gàng, phù hợp công sở.',
  '首页顶部标语': 'Khẩu hiệu đầu trang chủ',
  '在首页话题列表顶部展示社区格言「真诚 · 友善 · 团结 · 专业」。': 'Hiển thị phương châm cộng đồng "Chân thành · Thân thiện · Đoàn kết · Chuyên nghiệp" trên đầu danh sách chủ đề.',
  '按楼层顺序平铺阅读': 'Đọc phẳng theo thứ tự tầng',
  '严格按 #1 到末楼的发帖先后顺序线性排布，不再把子回复折叠在父楼下方；需要看原楼时点按引用条即可原地展开。': 'Xếp tuyến tính đúng thứ tự #1 đến tầng cuối, không gom trả lời con dưới tầng cha; chạm thanh trích dẫn để mở rộng tại chỗ.',
  '默认展开楼中楼回复': 'Mặc định mở rộng trả lời lồng nhau',
  '打开帖子时自动展开每层楼下方的关联回复串，无需逐层手动点击展开。': 'Tự mở rộng chuỗi trả lời dưới mỗi tầng khi mở chủ đề, không cần bấm thủ công từng tầng.',
  '显示楼层个人签名': 'Hiển thị chữ ký cá nhân của tầng',
  '展示作者在帖子与回复正文底部设置的个性化签名档与图片小尾巴。': 'Hiển thị chữ ký cá nhân hóa và hình ảnh đính kèm tác giả đặt cuối bài viết và trả lời.',
  '自动播放动态签名': 'Tự phát chữ ký động',
  '轻量主题下静态显示': 'Hiển thị tĩnh ở giao diện nhẹ',
  '停留在当前屏幕阅读时按需播放签名区的动图；快速滚动或离开屏幕时自动暂停以节省电量。': 'Phát ảnh động chữ ký khi dừng đọc trên màn hình; tự tạm dừng khi cuộn nhanh hoặc rời màn hình để tiết kiệm pin.',
  '仅提醒新发布的话题': 'Chỉ nhắc chủ đề mới đăng',
  '首页「动态」流顶部的新帖提示条只统计刚发布的新话题，忽略老帖子因为新增回复而被顶起的变动。': 'Thanh nhắc bài mới đầu luồng "Mới nhất" chỉ đếm chủ đề vừa đăng, bỏ qua bài cũ được đẩy lên do có trả lời mới.',
  '启动后自动打开首帖': 'Tự mở bài đầu tiên sau khi khởi động',
  '在平板或桌面宽屏双栏模式下进入首页时，自动在右侧阅读区加载列表第一篇话题，免去空白等待。': 'Khi vào trang chủ ở chế độ hai cột trên máy tính bảng/màn rộng, tự tải chủ đề đầu tiên vào khung đọc bên phải.',
  '一键快速收藏': 'Lưu nhanh một chạm',
  '点击收藏图标时立即加入书签，不再每次弹出备注与定时提醒设置窗；收藏后仍可在收藏列表中补充备注。': 'Bấm biểu tượng lưu là thêm vào dấu trang ngay, không hiện hộp thoại ghi chú và nhắc hẹn mỗi lần; vẫn có thể bổ sung ghi chú trong danh sách dấu trang.',
  '在屏幕边缘提供一个可自由上下拖动吸附的快捷刷新圆钮，单手浏览或长帖阅读时刷新更顺手。': 'Cung cấp nút làm mới nhanh ở mép màn hình, kéo di chuyển tự do lên xuống, tiện làm mới khi cầm một tay hoặc đọc bài dài.',
  '内置浏览器打开外链': 'Mở liên kết ngoài bằng trình duyệt tích hợp',
  '点击外部网页链接时使用系统安全内置标签页打开，无需跳出应用，也不会共享客户端登录凭据。': 'Mở liên kết web ngoài bằng thẻ duyệt an toàn tích hợp, không rời ứng dụng và không chia sẻ thông tin đăng nhập.',
  '锁定手机竖屏浏览': 'Khóa xoay dọc trên điện thoại',
  '侧躺刷帖时保持竖屏显示不自动旋转；平板与折叠屏展开状态下自动豁免。': 'Giữ màn hình dọc khi nằm nghiêng xem bài, không tự xoay; tự động miễn trừ trên máy tính bảng và màn hình gập mở.',
  '查看「默认打开站内链接」说明': 'Xem giải thích "Mở liên kết nội bộ mặc định"',
  '去开启': 'Mở cài đặt',
  '在系统设置中勾选关联 linux.do 域名后，点击外部聊天或浏览器里的分享链接即可直接拉起 Lindo。': 'Sau khi liên kết tên miền linux.do trong cài đặt hệ thống, bấm liên kết chia sẻ từ ứng dụng chat hoặc trình duyệt sẽ mở thẳng Lindo.',
  '主导航栏排序': 'Sắp xếp thanh điều hướng chính',
  '发现页板块排序': 'Sắp xếp mục ở trang Khám phá',
 },
 U + 'ui/LinDoApp.kt': {
  '我的帖子': 'Bài viết của tôi',
  '外观与动效': 'Giao diện & hiệu ứng',
  '保留主题色，自动关闭装饰动效并隐藏看板娘形象': 'Giữ màu chủ đề, tự tắt hiệu ứng trang trí và ẩn linh vật',
  '标准主题（默认）：保留毛玻璃层次、品牌主题色与社区视觉细节': 'Giao diện tiêu chuẩn (mặc định): giữ hiệu ứng kính mờ, màu thương hiệu và chi tiết hình ảnh cộng đồng',
  '配色预设': 'Bộ màu có sẵn',
  '阅读与排版': 'Đọc & trình bày',
  '导航与交互': 'Điều hướng & tương tác',
  '网络与系统': 'Mạng & hệ thống',
  '![正在上传 $safeName…](uploading://pending-$token)': '![Đang tải lên $safeName…](uploading://pending-$token)',
  '列 $it': 'Cột $it',
  '内容 ${r}-${c}': 'Nội dung ${r}-${c}',
  '解析中': 'Đang phân tích',
  '直达': 'Truy cập thẳng',
  '应用内打开官方主贴，查看版本说明与留言交流': 'Mở chủ đề chính thức trong ứng dụng để xem ghi chú phiên bản và bình luận',
  '通过站内私信直接沟通问题与建议': 'Trao đổi trực tiếp vấn đề và góp ý qua tin nhắn nội bộ',
  '提交 Bug 复现步骤或功能提案': 'Gửi các bước tái hiện lỗi hoặc đề xuất tính năng',
  '请求较频繁，请在 ${rateLimitRemainSecs} 秒后重试': 'Yêu cầu quá thường xuyên, vui lòng thử lại sau ${rateLimitRemainSecs} giây',
  '重试 (${rateLimitRemainSecs}s)': 'Thử lại (${rateLimitRemainSecs}s)',
  '${formatCompactNumber(pinnedReplies)} 回复': '${formatCompactNumber(pinnedReplies)} trả lời',
  '主贴暂不可编辑': 'Bài chính tạm thời không thể chỉnh sửa',
  '未能获取主贴内容，请稍后再试': 'Không lấy được nội dung bài chính, vui lòng thử lại sau',
  '加载主贴失败，请稍后重试': 'Tải bài chính thất bại, vui lòng thử lại sau',
  '主贴': 'Bài chính',
 },
 U + 'core/network/LinDoNetworkStack.kt': {
  '验证结果连续未生效，可切换为跟随系统网络后重试，或稍后再试。': 'Kết quả xác minh liên tục chưa có hiệu lực, hãy chuyển sang mạng hệ thống rồi thử lại, hoặc thử lại sau.',
  '验证结果连续未生效，当前网络出口可能不稳定，建议切换网络节点后点击重新加载。': 'Kết quả xác minh liên tục chưa có hiệu lực, cổng mạng hiện tại có thể không ổn định, nên đổi nút mạng rồi bấm Tải lại.',
  '验证结果连续未生效，请切换网络环境后点击重新加载，或稍后再试。': 'Kết quả xác minh liên tục chưa có hiệu lực, hãy đổi môi trường mạng rồi bấm Tải lại, hoặc thử lại sau.',
  '验证组件加载受阻，当前内置智能直连已关闭，可开启「智能推荐」后重试。': 'Thành phần xác minh bị chặn tải, kết nối trực tiếp thông minh tích hợp đang tắt, hãy bật "Đề xuất thông minh" rồi thử lại.',
  '验证组件连接异常，请点击重新加载，或切换网络节点后重试。': 'Kết nối thành phần xác minh gặp lỗi, hãy bấm Tải lại hoặc đổi nút mạng rồi thử lại.',
  '验证组件连接中断，请检查网络或点击重新加载。': 'Kết nối thành phần xác minh bị ngắt, hãy kiểm tra mạng hoặc bấm Tải lại.',
  'Lindo 诊断日志': 'Nhật ký chẩn đoán Lindo',
  '该楼层短评已达上限': 'Tầng này đã đạt giới hạn bình luận ngắn',
  '已经发过短评': 'Đã gửi bình luận ngắn rồi',
 },
 U + 'ui/LinDoMascot.kt': {
  '近期多次触发安全验证，当前网络出口可能波动，建议切换更稳定的网络节点或稍后再试。': 'Gần đây liên tục kích hoạt xác minh bảo mật, cổng mạng hiện tại có thể chập chờn, nên đổi nút mạng ổn định hơn hoặc thử lại sau.',
  '近期多次触发安全验证。已自动为您切换直连边缘节点，建议稍缓连续刷新；若仍反复出现，可导出诊断日志以便排查。': 'Gần đây liên tục kích hoạt xác minh bảo mật. Đã tự chuyển sang nút biên kết nối trực tiếp, nên hãm việc làm mới liên tục; nếu vẫn tái diễn, có thể xuất nhật ký chẩn đoán để kiểm tra.',
  '近期多次触发安全验证，建议稍缓连续刷新或切换网络；若仍反复出现，可导出诊断日志以便排查。': 'Gần đây liên tục kích hoạt xác minh bảo mật, nên hãm làm mới liên tục hoặc đổi mạng; nếu vẫn tái diễn, có thể xuất nhật ký chẩn đoán để kiểm tra.',
 },
 U + 'ui/LindoAppUpdateDialog.kt': {
  '在浏览器查看发布页': 'Xem trang phát hành trên trình duyệt',
  '当前版本 v${info.currentVersionName}': 'Phiên bản hiện tại v${info.currentVersionName}',
  '正在校验安装包…': 'Đang kiểm tra gói cài đặt…',
  '正在下载更新…': 'Đang tải bản cập nhật…',
 },
 U + 'ui/MessagesCenterControls.kt': {
  '有未读聊天': 'Có trò chuyện chưa đọc',
  '$label 条未读': '$label chưa đọc',
  '有新消息': 'Có tin nhắn mới',
 },
 U + 'ui/PostFloorFooterBar.kt': {
  '编辑书签': 'Sửa dấu trang',
  '收藏本楼': 'Lưu tầng này',
  '查看表态成员': 'Xem thành viên đã bày tỏ',
  '编辑历史 (v${post.version})': 'Lịch sử chỉnh sửa (v${post.version})',
  '取消采纳解答': 'Hủy chấp nhận câu trả lời',
  '采纳最佳解答': 'Chấp nhận câu trả lời hay nhất',
  '登录后举报违规发言': 'Đăng nhập để báo cáo nội dung vi phạm',
  '登录后可向社区版主反馈垃圾广告或不当内容': 'Sau khi đăng nhập có thể báo quảng cáo rác hoặc nội dung không phù hợp cho quản trị viên',
 },
 U + 'ui/SearchDirectLinkControls.kt': {
  ' · 末楼': ' · tầng cuối',
  ' · 第 ${target.postNumber} 楼': ' · tầng ${target.postNumber}',
  '直达帖子 #${target.topicId}$floorSuffix': 'Truy cập thẳng bài #${target.topicId}$floorSuffix',
  '直达楼层短链 #${target.postId}': 'Truy cập thẳng link ngắn tầng #${target.postId}',
  '解析中…': 'Đang phân tích…',
  '回车直达': 'Enter để truy cập',
  '未能解析楼层短链 #$postId，请检查链接是否有效': 'Không phân tích được link ngắn tầng #$postId, hãy kiểm tra liên kết có hợp lệ không',
  '解析楼层短链 #$postId 失败，请稍后重试': 'Phân tích link ngắn tầng #$postId thất bại, vui lòng thử lại sau',
 },
 U + 'ui/SettingsActions.kt': {
  '关闭': 'Đóng',
 },
 U + 'ui/SettingsControls.kt': {
  '收起说明': 'Thu gọn giải thích',
  '查看说明': 'Xem giải thích',
  '查看「$title」说明': 'Xem giải thích "$title"',
 },
 U + 'ui/UserMyTopicsSheet.kt': {
  '我的帖子': 'Bài viết của tôi',
  '暂未发布过话题': 'Chưa đăng chủ đề nào',
  '主题': 'Chủ đề',
  '回复': 'Trả lời',
  '徽章': 'Huy hiệu',
 },
 U + 'ui/DebugDiagnosticsSheet.kt': {
  '选择时间范围导出本地运行日志用于排查异常，导出时会自动剔除 Cookie、Token 等隐私信息。': 'Chọn khoảng thời gian để xuất nhật ký chạy cục bộ nhằm tìm sự cố; khi xuất sẽ tự loại bỏ Cookie, Token và thông tin riêng tư.',
  '清空本地已记录的日志？': 'Xóa nhật ký đã ghi cục bộ?',
  '同时发送给 @${AuthorFeedbackSpec.AUTHOR_USERNAME}': 'Đồng thời gửi cho @${AuthorFeedbackSpec.AUTHOR_USERNAME}',
 },
 U + 'ui/FeatureControls.kt': {
  '抢先体验尚未正式发布的新功能与问题修复。测试版仅在此手动检查获取，不会触发全局更新打扰；正式版发布后可随时平滑覆盖升级，不影响本地数据。': 'Dùng thử sớm tính năng mới và bản sửa lỗi chưa phát hành chính thức. Bản thử nghiệm chỉ kiểm tra thủ công ở đây, không làm phiền cập nhật toàn cục; khi bản chính thức ra có thể nâng cấp đè mượt mà, không ảnh hưởng dữ liệu.',
  '未登录时打开应用直接进入首页看帖，跳过欢迎登录引导页。': 'Khi chưa đăng nhập, mở ứng dụng vào thẳng trang chủ xem bài, bỏ qua trang chào đăng nhập.',
 },
 U + 'ui/ChatPanel.kt': {
  '${date.year}年': '${date.year}',
  '${date.monthValue}月${date.dayOfMonth}日': '${date.dayOfMonth}/${date.monthValue}',
 },
}

def apply_mapping(s, mapping):
    protected = []
    def protect(m):
        protected.append(m.group(0))
        return f'\x00{len(protected)-1}\x00'
    s = re.sub(r'platformCopy\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)', protect, s)
    out = []
    for line in s.splitlines(keepends=True):
        st = line.lstrip()
        if st.startswith('//') or st.startswith('*') or st.startswith('/*'):
            out.append(line); continue
        def repl(m):
            key = m.group(1)
            vi = mapping.get(key)
            if vi is None:
                return m.group(0)
            vi_src = vi.replace('\\', '\\\\').replace('"', '\\"')
            return f'platformCopy("{key}", "{vi_src}")'
        out.append(re.sub(r'"((?:[^"\\]|\\.)*)"', repl, line))
    s = ''.join(out)
    s = re.sub('\x00(\\d+)\x00', lambda m: protected[int(m.group(1))], s)
    if 'platformCopy(' in s and 'import do_.linux.lindo.core.copy.platformCopy' not in s:
        s = re.sub(r'(^package .*\n)', r'\1import do_.linux.lindo.core.copy.platformCopy\n', s, count=1)
    return s

def apply_enum(s):
    def repl(m):
        pre, name, orig, vi, tail = m.groups()
        if vi is None:
            vi = enum_map.get(orig)
        if vi is None:
            return m.group(0)
        return f'{pre}{name}("{orig}", "{vi}"){tail}'
    return re.sub(r'^(\s*)([A-Z][A-Z0-9_]+)\(\s*"((?:[^"\\]|\\.)*)"\s*(?:,\s*"((?:[^"\\]|\\.)*)")?\s*\)(,?.*)$', repl, s, flags=re.M)

unmerged = [l.strip() for l in open(unmerged_file) if l.strip()]
for path in unmerged:
    if path.endswith('LinDoCopyContract.kt'):
        sh('git', 'checkout', '--ours', '--', path)
        p = Path(path); s = p.read_text()
        anchor = '                clean.contains("登录状态已过期") ||\n'
        add = ('                clean.contains("登录状态已失效") ||\n'
               '                clean.contains("you need to be logged in", ignoreCase = true) ||\n'
               '                clean.contains("not logged in", ignoreCase = true) ||\n'
               '                clean.contains(LinDoNetworkCopy.AUTH_EXPIRED_RELOGIN_RETRY.text) ||\n')
        assert anchor in s, 'anchor missing'
        s = s.replace(anchor, anchor + add, 1)
        p.write_text(s)
    else:
        sh('git', 'checkout', '--theirs', '--', path)
        p = Path(path); s = p.read_text()
        if '/core/copy/' in path:
            s = apply_enum(s)
        elif '/ui/' in path or '/core/network/' in path:
            s = apply_mapping(s, wrap_map)
        p.write_text(s)
    sh('git', 'add', path)

UPSTREAM_167 = sh('git', 'rev-parse', 'FETCH_HEAD').strip()
changed = set(sh('git', 'diff', '--name-only', UPSTREAM_165, UPSTREAM_167, '--', 'composeApp/src/commonMain', 'composeApp/src/androidMain').splitlines())
for rel in sorted(changed):
    p = Path(rel)
    if not p.exists():
        continue
    s = p.read_text(); orig = s
    if '/core/copy/' in rel and rel.endswith('Copy.kt'):
        s = apply_enum(s)
        s = re.sub(r'enum class (LinDo\w+Copy)\(override val text: String\) : LinDoCopyEntry \{',
                   r'enum class \1(original: String, vietnamese: String = original) : LinDoCopyEntry {', s, count=1)
        s = s.replace('    override fun toString(): String = text\n}',
                      '    override val text = platformCopy(original, vietnamese)\n    override fun toString(): String = text\n}')
    elif rel in FILE_WRAP:
        s = apply_mapping(s, FILE_WRAP[rel])
    if s != orig:
        p.write_text(s)

report = []
for rel in sorted(changed):
    p = Path(rel)
    if not p.exists() or not rel.endswith('.kt'):
        continue
    s = p.read_text()
    masked = re.sub(r'platformCopy\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"(?:[^"\\]|\\.)*"\s*\)',
                    lambda m: 'platformCopy("__VI__")', s)
    masked = re.sub(r'^(\s*[A-Z][A-Z0-9_]+\(\s*)"((?:[^"\\]|\\.)*)"(\s*,\s*"(?:[^"\\]|\\.)*"\s*\))',
                    r'\1"__VI__"\3', masked, flags=re.M)
    for i, line in enumerate(masked.splitlines(), 1):
        st = line.lstrip()
        if st.startswith('//') or st.startswith('*') or st.startswith('/*'):
            continue
        for m in re.finditer(r'"((?:[^"\\]|\\.)*)"', line):
            t = m.group(1)
            if re.search(r'[\u4e00-\u9fff]', t):
                report.append(f'{rel}:{i}: {t}')
print('=== REMAINING CHINESE ===')
print(f'TOTAL={len(report)}')
for r in report:
    print(r)
