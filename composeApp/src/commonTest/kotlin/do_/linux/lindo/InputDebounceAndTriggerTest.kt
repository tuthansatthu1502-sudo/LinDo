package do_.linux.lindo

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import do_.linux.lindo.core.compose.ComposerAction
import do_.linux.lindo.core.compose.ComposerDraft
import do_.linux.lindo.core.compose.LocalComposerDrafts
import do_.linux.lindo.ui.ImeInputGuard
import do_.linux.lindo.ui.detectInlineComposerTriggers
import do_.linux.lindo.ui.resolveSplitPaneArrowShortcut
import do_.linux.lindo.ui.trimmedTextLength
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InputDebounceAndTriggerTest {

    @Test
    fun detectInlineComposerTriggersHandlesMentionEmojiLongDocsAndImeGuard() {
        // Basic @mention and :emoji triggers
        val (m1, e1) = detectInlineComposerTriggers("hello @lin_do", cursor = 13, isImeComposing = false)
        assertEquals("lin_do", m1)
        assertNull(e1)

        val (m2, e2) = detectInlineComposerTriggers("nice :roc", cursor = 9, isImeComposing = false)
        assertNull(m2)
        assertEquals("roc", e2)

        // Active IME composition suppresses inline trigger detection
        val (mIme, eIme) = detectInlineComposerTriggers("hello @lin", cursor = 10, isImeComposing = true)
        assertNull(mIme)
        assertNull(eIme)

        // Long 10KB document: O(1) cursor tail window still accurately matches trigger near cursor
        val longPrefix = "a".repeat(10_000) + " "
        val longText = "${longPrefix}@neo_admin"
        val (mLong, eLong) = detectInlineComposerTriggers(longText, cursor = longText.length, isImeComposing = false)
        assertEquals("neo_admin", mLong)
        assertNull(eLong)

        // Email address does not falsely trigger @mention
        val (mEmail, _) = detectInlineComposerTriggers("user@example.com", cursor = 16, isImeComposing = false)
        assertNull(mEmail)
    }

    @Test
    fun imeInputGuardFreezesQueryDuringCompositionAndClearsImmediatelyOnEmpty() {
        val composing = TextFieldValue(
            text = "nihao",
            selection = TextRange(5),
            composition = TextRange(0, 5)
        )
        assertEquals("old", ImeInputGuard.resolveCommittedQuery("old", composing))

        val committed = TextFieldValue(
            text = "你好",
            selection = TextRange(2),
            composition = null
        )
        assertEquals("你好", ImeInputGuard.resolveCommittedQuery("old", committed))

        val cleared = TextFieldValue(
            text = "",
            selection = TextRange(0),
            composition = TextRange(0, 0)
        )
        assertEquals("", ImeInputGuard.resolveCommittedQuery("你好", cleared))
    }

    @Test
    fun resolveSplitPaneArrowShortcutTransitionsCleanlyAcrossThreeStates() {
        // Split -> Cmd+Left folds left when a topic is open
        assertEquals(true to false, resolveSplitPaneArrowShortcut(false, false, canFoldLeft = true, foldLeft = true))
        // Split -> Cmd+Left stays Split when no topic is open
        assertEquals(false to false, resolveSplitPaneArrowShortcut(false, false, canFoldLeft = false, foldLeft = true))
        // Left-folded -> Cmd+Right restores Split
        assertEquals(false to false, resolveSplitPaneArrowShortcut(true, false, canFoldLeft = true, foldLeft = false))
        // Split -> Cmd+Right folds right
        assertEquals(false to true, resolveSplitPaneArrowShortcut(false, false, canFoldLeft = true, foldLeft = false))
        // Right-folded -> Cmd+Left restores Split
        assertEquals(false to false, resolveSplitPaneArrowShortcut(false, true, canFoldLeft = true, foldLeft = true))
        // Clamped ends stay idempotent
        assertEquals(true to false, resolveSplitPaneArrowShortcut(true, false, canFoldLeft = true, foldLeft = true))
        assertEquals(false to true, resolveSplitPaneArrowShortcut(false, true, canFoldLeft = true, foldLeft = false))
    }

    @Test
    fun detectInlineComposerTriggersFastPathNewlinesAndBoundaryAccuracy() {
        // 1. Long 50KB document with no trigger characters returns null cleanly
        val hugeProse = "这是一段很长的中文与 English 混合技术文档段落。".repeat(2_000)
        val (mNone, eNone) = detectInlineComposerTriggers(hugeProse, cursor = hugeProse.length, isImeComposing = false)
        assertNull(mNone)
        assertNull(eNone)

        // 2. Email whose '@' falls right on the 64-char window boundary must NOT falsely match
        val emailAtBoundary = "prefix_" + "a".repeat(80) + "user@" + "b".repeat(63)
        val (mEmailBoundary, _) = detectInlineComposerTriggers(emailAtBoundary, cursor = emailAtBoundary.length, isImeComposing = false)
        assertNull(mEmailBoundary)

        // 3. Newline boundaries work for both @mention and :emoji
        assertEquals("alice" to null, detectInlineComposerTriggers("line1\n@alice", cursor = 12, isImeComposing = false))
        assertEquals(null to "smile", detectInlineComposerTriggers("line1\n:smile", cursor = 12, isImeComposing = false))
        assertEquals("linuxdo" to null, detectInlineComposerTriggers("你好 ＠linuxdo", cursor = 11, isImeComposing = false))

        // 4. Cursor mid-document only inspects text before cursor
        val midDoc = "hello @bob and :fire later"
        assertEquals("bob" to null, detectInlineComposerTriggers(midDoc, cursor = 10, isImeComposing = false))
        assertEquals(null to "fire", detectInlineComposerTriggers(midDoc, cursor = 20, isImeComposing = false))
    }

    @Test
    fun trimmedTextLengthMatchesTrimLengthWithoutAllocations() {
        val samples = listOf(
            "",
            "   \t\n  ",
            "a",
            "  hello world  ",
            "\n\t中文测试\r\n",
            "   🚀 性能测试   "
        )
        for (sample in samples) {
            assertEquals(sample.trim().length, trimmedTextLength(sample), "Mismatch for '$sample'")
        }
    }

    @Test
    fun localComposerDraftSaveNeverBlocksCallerThreadDuringSlowIoPersist() {
        val prevPersist = LocalComposerDrafts.onPersist
        val enteredIo = CountDownLatch(1)
        val releaseIo = CountDownLatch(1)
        val payloads = CopyOnWriteArrayList<String?>()
        try {
            LocalComposerDrafts.onPersist = null
            LocalComposerDrafts.clearAll()
            LocalComposerDrafts.onPersist = { encoded ->
                payloads.add(encoded)
                if (encoded != null && enteredIo.count > 0) {
                    enteredIo.countDown()
                    releaseIo.await(3, TimeUnit.SECONDS)
                }
            }

            // Trigger an immediate persist via remove + save, or save + wait for debounce
            LocalComposerDrafts.save(
                ComposerDraft(
                    owner = "perf_user",
                    key = "topic_perf_1",
                    action = ComposerAction.REPLY,
                    raw = "第一版草稿内容",
                    updatedAt = 1000L
                )
            )
            // Kick off background IO immediately via a parallel flush thread to simulate Keystore encryption in flight
            val bgFlush = Thread { LocalComposerDrafts.flushPendingPersist() }
            bgFlush.start()
            assertTrue(enteredIo.await(3, TimeUnit.SECONDS), "Expected background persist callback to enter IO")

            // While IO/Keystore persist is blocked holding ioWriteLock, UI-thread save() MUST return immediately
            val startNs = System.nanoTime()
            LocalComposerDrafts.save(
                ComposerDraft(
                    owner = "perf_user",
                    key = "topic_perf_1",
                    action = ComposerAction.REPLY,
                    raw = "第二版草稿内容_不卡顿",
                    updatedAt = 2000L
                )
            )
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            assertTrue(elapsedMs < 100L, "save() must not block on in-flight IO persist (took ${elapsedMs}ms)")

            // Unblock the first IO write and flush to ensure the second draft is cleanly persisted
            releaseIo.countDown()
            bgFlush.join(3_000L)
            LocalComposerDrafts.flushPendingPersist()
            assertTrue(
                payloads.any { it != null && it.contains("第二版草稿内容_不卡顿") },
                "Latest draft written during in-flight IO must still be persisted on flush"
            )
        } finally {
            releaseIo.countDown()
            LocalComposerDrafts.onPersist = null
            LocalComposerDrafts.clearAll()
            LocalComposerDrafts.onPersist = prevPersist
        }
    }

    @Test
    fun localComposerDraftClearAllDoesNotSwallowConcurrentSave() {
        val prevPersist = LocalComposerDrafts.onPersist
        val enteredClearPersist = CountDownLatch(1)
        val releaseClearPersist = CountDownLatch(1)
        val payloads = CopyOnWriteArrayList<String?>()
        try {
            LocalComposerDrafts.onPersist = null
            LocalComposerDrafts.clearAll()
            LocalComposerDrafts.save(
                ComposerDraft(
                    owner = "race_user",
                    key = "topic_old",
                    action = ComposerAction.REPLY,
                    raw = "旧草稿",
                    updatedAt = 1000L
                )
            )
            LocalComposerDrafts.onPersist = { encoded ->
                payloads.add(encoded)
                if (encoded == null && enteredClearPersist.count > 0) {
                    enteredClearPersist.countDown()
                    releaseClearPersist.await(3, TimeUnit.SECONDS)
                }
            }

            // Thread A runs clearAll() and pauses inside onPersist(null) after drafts.clear()
            val clearThread = Thread { LocalComposerDrafts.clearAll() }
            clearThread.start()
            assertTrue(enteredClearPersist.await(3, TimeUnit.SECONDS), "Expected clearAll() to invoke onPersist(null)")

            // Thread B saves a brand-new draft while clearAll() is still inside ioWriteLock
            LocalComposerDrafts.save(
                ComposerDraft(
                    owner = "race_user",
                    key = "topic_new",
                    action = ComposerAction.REPLY,
                    raw = "并发保存的新草稿",
                    updatedAt = 2000L
                )
            )

            releaseClearPersist.countDown()
            clearThread.join(3_000L)

            // Subsequent flush MUST still see the newer generation and persist the new draft
            LocalComposerDrafts.flushPendingPersist()
            assertEquals("并发保存的新草稿", LocalComposerDrafts.get("race_user", "topic_new")?.raw)
            assertTrue(
                payloads.lastOrNull()?.contains("并发保存的新草稿") == true,
                "Concurrent save during clearAll() must not be swallowed, payloads=$payloads"
            )
        } finally {
            releaseClearPersist.countDown()
            LocalComposerDrafts.onPersist = null
            LocalComposerDrafts.clearAll()
            LocalComposerDrafts.onPersist = prevPersist
        }
    }

    @Test
    fun localComposerDraftIoExceptionDoesNotCrashAndRetriesOnNextFlush() {
        val prevPersist = LocalComposerDrafts.onPersist
        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val persistedPayloads = CopyOnWriteArrayList<String>()
        val firstFailureObserved = CountDownLatch(1)
        try {
            LocalComposerDrafts.onPersist = null
            LocalComposerDrafts.clearAll()
            LocalComposerDrafts.onPersist = { encoded ->
                if (encoded != null) {
                    if (attempts.incrementAndGet() == 1) {
                        firstFailureObserved.countDown()
                        throw IllegalStateException("Simulated AndroidKeyStore transient failure")
                    }
                    persistedPayloads.add(encoded)
                }
            }

            // First background debounced write throws on Dispatchers.IO: must NOT crash or advance persistedGeneration
            LocalComposerDrafts.save(
                ComposerDraft(
                    owner = "retry_user",
                    key = "topic_retry",
                    action = ComposerAction.REPLY,
                    raw = "IO异常恢复后落盘",
                    updatedAt = 3000L
                )
            )
            assertTrue(firstFailureObserved.await(3, TimeUnit.SECONDS), "Expected scheduled IO persist attempt")
            // Give the IO coroutine a brief moment to unwind safely without crashing
            Thread.sleep(60L)
            assertTrue(persistedPayloads.isEmpty(), "First attempt threw and must not record success")

            // Next flush MUST retry because persistedGeneration did not advance on failure
            LocalComposerDrafts.flushPendingPersist()
            assertTrue(
                persistedPayloads.any { it.contains("IO异常恢复后落盘") },
                "Flush after transient IO failure must retry and persist draft, attempts=${attempts.get()}"
            )
        } finally {
            LocalComposerDrafts.onPersist = null
            LocalComposerDrafts.clearAll()
            LocalComposerDrafts.onPersist = prevPersist
        }
    }
}
