package do_.linux.lindo

import do_.linux.lindo.ui.canAutoOpenFirstTopic
import do_.linux.lindo.ui.resolveReaderPaneCollapsedOnWideLayout
import do_.linux.lindo.ui.shouldInterceptBackToRestoreReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderPaneCollapseDefaultsTest {

    @Test
    fun wideLayoutCollapsesEmptyReaderByDefaultButExpandsWithOpenTopicOrManualExpand() {
        // 新用户首次进入宽屏 / 折叠屏从窄屏展开：无帖子 -> 默认收起
        assertTrue(resolveReaderPaneCollapsedOnWideLayout(hasActiveTopic = false, manuallyExpanded = false))
        // 已有打开的帖子 -> 展开
        assertFalse(resolveReaderPaneCollapsedOnWideLayout(hasActiveTopic = true, manuallyExpanded = false))
        assertFalse(resolveReaderPaneCollapsedOnWideLayout(hasActiveTopic = true, manuallyExpanded = true))
        // 用户主动手动展开过空右栏 -> 保持展开
        assertFalse(resolveReaderPaneCollapsedOnWideLayout(hasActiveTopic = false, manuallyExpanded = true))
    }

    @Test
    fun autoOpenFirstTopicIgnoresDefaultCollapseButRespectsManualCollapseAndExplicitClose() {
        // 默认「无帖自动收起」不算用户主动收起：冷启动仍可自动打开首帖
        assertTrue(canAutoOpenFirstTopic(readerClosed = false, readerManuallyCollapsed = false))
        // 用户主动手动收起 / 主动关闭话题后不再自动弹开
        assertFalse(canAutoOpenFirstTopic(readerClosed = false, readerManuallyCollapsed = true))
        assertFalse(canAutoOpenFirstTopic(readerClosed = true, readerManuallyCollapsed = false))
        assertFalse(canAutoOpenFirstTopic(readerClosed = true, readerManuallyCollapsed = true))
    }

    @Test
    fun systemBackIsNotSwallowedByDefaultCollapsedEmptyReader() {
        // 默认收起的空右栏（无帖子、非手动收起）：返回键照常退出
        assertFalse(
            shouldInterceptBackToRestoreReader(
                isWideHome = true,
                isReaderCollapsed = true,
                hasActiveTopic = false,
                readerManuallyCollapsed = false
            )
        )
        // 用户主动手动收起 -> 返回键恢复双栏
        assertTrue(
            shouldInterceptBackToRestoreReader(
                isWideHome = true,
                isReaderCollapsed = true,
                hasActiveTopic = false,
                readerManuallyCollapsed = true
            )
        )
        // 有打开帖子但右栏被收起 -> 返回键恢复双栏
        assertTrue(
            shouldInterceptBackToRestoreReader(
                isWideHome = true,
                isReaderCollapsed = true,
                hasActiveTopic = true,
                readerManuallyCollapsed = false
            )
        )
        // 右栏已展开 / 非宽屏首页 -> 不拦截
        assertFalse(shouldInterceptBackToRestoreReader(true, false, true, false))
        assertFalse(shouldInterceptBackToRestoreReader(false, true, true, true))
        assertEquals(
            false,
            shouldInterceptBackToRestoreReader(
                isWideHome = false,
                isReaderCollapsed = true,
                hasActiveTopic = false,
                readerManuallyCollapsed = false
            )
        )
    }
}
