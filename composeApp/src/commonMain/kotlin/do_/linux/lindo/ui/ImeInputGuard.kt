package do_.linux.lindo.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.delay

/**
 * 移动端 / 桌面 Compose 输入法（IME）组合态保护工具：
 * 1. 当拼音/五笔/日韩输入法处于活跃组合态（`composition != null`）时，阻止回车/发送/搜索误触发提交；
 * 2. 单行输入框归一化换行符时，若不含换行则原样保留 `TextFieldValue`（避免打断正在拼写的组合下划线）。
 */
object ImeInputGuard {

    fun canSubmitAction(value: TextFieldValue): Boolean = value.composition == null

    fun normalizeSingleLine(value: TextFieldValue): TextFieldValue {
        if (!value.text.contains('\n') && !value.text.contains('\r')) {
            return value
        }
        val cleaned = value.text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        return value.copy(text = cleaned)
    }

    /**
     * 搜索框 IME 组合态隔离：拼音尚未选词/按空格上屏（`composition != null`）时冻结已提交搜索词，
     * 避免每打一个拼音字母就把本地列表闪空或把半截拼音发往后端检索；清空时立即生效。
     */
    fun resolveCommittedQuery(previousCommitted: String, currentField: TextFieldValue): String {
        if (currentField.text.isEmpty()) return ""
        return if (currentField.composition != null) previousCommitted else currentField.text
    }
}

/**
 * 通用输入防抖状态：
 * - 首次挂载时直接采用初始值（0ms 立即渲染，不拖慢切换预览/打开面板）；
 * - 清空（`rawValue.isEmpty()`）时 0ms 立即生效；
 * - 高频连续输入期间仅在静默 [delayMs] 后下发最新值，避免每键触发重度 AST 解析、全量列表扫描或高亮重建。
 */
@Composable
internal fun rememberDebouncedValue(
    rawValue: String,
    delayMs: Long = 160L,
    immediateWhenEmpty: Boolean = true,
    resetKey: Any? = Unit
): State<String> {
    val debounced = remember(resetKey) { mutableStateOf(rawValue) }
    LaunchedEffect(resetKey, rawValue, delayMs, immediateWhenEmpty) {
        if (rawValue == debounced.value) return@LaunchedEffect
        if (immediateWhenEmpty && rawValue.isEmpty()) {
            debounced.value = ""
            return@LaunchedEffect
        }
        if (delayMs > 0L) {
            delay(delayMs)
        }
        debounced.value = rawValue
    }
    return debounced
}
