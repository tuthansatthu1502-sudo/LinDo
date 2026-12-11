package do_.linux.lindo.ui

/**
 * 宽屏双栏（平板 / 折叠屏展开 / 桌面）右侧阅读栏的默认收起策略。
 *
 * 规则：右侧没有任何打开的帖子时默认收起（避免新用户首次打开就看到一大块空白占位），
 * 用户可随时通过「展开阅读区」按钮或 Cmd/Ctrl + ← / → 手动展开；打开任意帖子时自动展开。
 * 以纯函数承载状态转换，便于单测，且不增加 `LinDoApp` Composable 的字节码 / 寄存器压力。
 */

/**
 * 进入（或切换到）宽屏布局时右侧阅读栏是否应当收起：
 * 有打开的帖子 -> 展开；无帖子且用户未主动手动展开 -> 默认收起。
 */
internal fun resolveReaderPaneCollapsedOnWideLayout(
    hasActiveTopic: Boolean,
    manuallyExpanded: Boolean
): Boolean = !hasActiveTopic && !manuallyExpanded

/**
 * 「自动打开首页第一帖」是否仍可触发：只要用户没有主动手动收起右栏、也没有主动关闭过话题即可
 * （默认的「无帖自动收起」不算用户主动收起）。
 */
internal fun canAutoOpenFirstTopic(
    readerClosed: Boolean,
    readerManuallyCollapsed: Boolean
): Boolean = !readerClosed && !readerManuallyCollapsed

/**
 * 系统返回键是否应当用于「恢复被收起的右侧阅读栏」：
 * 仅当右栏是被用户主动收起、或收起时仍有打开的帖子才拦截；
 * 默认的「无帖自动收起」状态下返回键应当照常退出，不能被一个空白右栏吞掉。
 */
internal fun shouldInterceptBackToRestoreReader(
    isWideHome: Boolean,
    isReaderCollapsed: Boolean,
    hasActiveTopic: Boolean,
    readerManuallyCollapsed: Boolean
): Boolean = isWideHome && isReaderCollapsed && (hasActiveTopic || readerManuallyCollapsed)
