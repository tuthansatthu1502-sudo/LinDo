package do_.linux.lindo

import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostReplyLandingMode
import do_.linux.lindo.core.model.ReaderScrollAnchor
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.model.computeAlignItemBottomScrollOffset
import do_.linux.lindo.core.model.mergeFetchedTailPostsWithFallback
import do_.linux.lindo.core.model.mergeInlineReplyPosts
import do_.linux.lindo.core.model.mergeJumpWindowDetail
import do_.linux.lindo.core.model.middleGapStreamIdsBetween
import do_.linux.lindo.core.model.planPostReplyPublish
import do_.linux.lindo.core.model.readerPostsStartItemIndex
import do_.linux.lindo.core.model.previousUnloadedStreamIds
import do_.linux.lindo.core.model.resolveContiguousJumpWindowPosts
import do_.linux.lindo.core.model.resolveOptimisticInlineCacheCount
import do_.linux.lindo.core.model.resolveReaderPostLazyIndex
import do_.linux.lindo.core.model.resolveRestoredAnchorScrollTarget
import do_.linux.lindo.core.model.selectBelowGapAnchor
import do_.linux.lindo.core.model.shouldFetchMiddleGapFromBelow
import do_.linux.lindo.core.model.shouldPreserveBelowGapAnchor
import do_.linux.lindo.core.model.shouldUseTailJumpWindow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostReplyJumpTest {

    private fun makePost(
        id: Int,
        postNumber: Int,
        replyToPostNumber: Int? = null,
        replyCount: Int = 0,
        username: String = "user_$postNumber"
    ): PostItemModel = PostItemModel(
        id = id,
        topicId = 9901,
        postNumber = postNumber,
        userId = 100 + postNumber,
        username = username,
        displayName = username,
        cookedHtml = "<p>楼层 #$postNumber 正文</p>",
        createdAtText = "刚刚",
        replyCount = replyCount,
        replyToPostNumber = replyToPostNumber
    )

    private fun makePaginatedTopic80(loadedRange: IntRange = 1..20): TopicDetailModel {
        val streamIds = (1..80).map { 1000 + it }
        val posts = loadedRange.map { n ->
            makePost(
                id = 1000 + n,
                postNumber = n,
                replyToPostNumber = if (n == 12) 5 else null,
                replyCount = if (n == 5) 2 else 0
            )
        }
        return TopicDetailModel(
            id = 9901,
            title = "长帖分页回帖测试",
            categoryName = "开发调优",
            postsCount = 80,
            highestPostNumber = 80,
            posts = posts,
            streamIds = streamIds
        )
    }

    @Test
    fun paginatedReplyToFloorKDoesNotCreateArtificialGapAndMergesInlineCache() {
        val detail = makePaginatedTopic80(1..20)
        val cachedRemoteReply45 = makePost(id = 1045, postNumber = 45, replyToPostNumber = 5)
        val newPost81 = makePost(id = 1081, postNumber = 81, replyToPostNumber = 5, username = "jedilus")

        val plan = planPostReplyPublish(
            currentDetail = detail,
            newPost = newPost81,
            existingInlineCachedPostsProvider = { parentId ->
                if (parentId == 1005) listOf(cachedRemoteReply45) else emptyList()
            }
        )

        assertEquals(PostReplyLandingMode.INLINE_UNDER_PARENT, plan.mode)
        assertFalse(plan.needsTailFetch)
        assertEquals(1005, plan.parentPostId)
        assertEquals(5, plan.parentPostNumber)
        assertEquals(3, plan.updatedInlineReplyCount)
        assertEquals(listOf(12, 45, 81), plan.mergedInlineReplies.map { it.postNumber })

        // Must NOT insert #81 into detail.posts across the 60-post unloaded gap (#21..#80)
        assertEquals((1..20).toList(), plan.updatedDetail.posts.map { it.postNumber })
        assertEquals(3, plan.updatedDetail.posts.first { it.postNumber == 5 }.replyCount)
        assertEquals(81, plan.updatedDetail.postsCount)
        assertEquals(81, plan.updatedDetail.highestPostNumber)
        assertEquals(81, plan.updatedDetail.streamIds.size)
        assertEquals(1081, plan.updatedDetail.streamIds.last())

        // Verify zero artificial middle gap exists between any adjacent loaded posts
        val loadedIds = plan.updatedDetail.posts.map { it.id }.toSet()
        for (i in 0 until plan.updatedDetail.posts.lastIndex) {
            val gap = middleGapStreamIdsBetween(
                streamIds = plan.updatedDetail.streamIds,
                upperPostId = plan.updatedDetail.posts[i].id,
                lowerPostId = plan.updatedDetail.posts[i + 1].id,
                loadedIds = loadedIds
            )
            assertTrue(gap.isEmpty(), "Expected zero middle gap between loaded floors, got $gap")
        }
    }

    @Test
    fun trueTailReplyToFloorKAppendsToPostsAndTargetsInlineUnderParent() {
        val detail = TopicDetailModel(
            id = 9902,
            title = "短帖回楼测试",
            categoryName = "开发调优",
            postsCount = 3,
            highestPostNumber = 3,
            posts = listOf(makePost(201, 1), makePost(202, 2), makePost(203, 3)),
            streamIds = listOf(201, 202, 203)
        )
        val newPost4 = makePost(id = 204, postNumber = 4, replyToPostNumber = 2, username = "jedilus")

        val plan = planPostReplyPublish(currentDetail = detail, newPost = newPost4)

        assertEquals(PostReplyLandingMode.INLINE_UNDER_PARENT, plan.mode)
        assertFalse(plan.needsTailFetch)
        assertEquals(202, plan.parentPostId)
        assertEquals(2, plan.parentPostNumber)
        assertEquals(1, plan.updatedInlineReplyCount)
        assertEquals(listOf(4), plan.mergedInlineReplies.map { it.postNumber })
        assertEquals(listOf(1, 2, 3, 4), plan.updatedDetail.posts.map { it.postNumber })
        assertEquals(1, plan.updatedDetail.posts.first { it.postNumber == 2 }.replyCount)
        assertEquals(listOf(201, 202, 203, 204), plan.updatedDetail.streamIds)
    }

    @Test
    fun paginatedReplyToTopicAndOpComputesTailWindowWithoutImmediateGap() {
        val detail = makePaginatedTopic80(1..20)
        for (replyTo in listOf(null, 1)) {
            val newPost81 = makePost(id = 1081, postNumber = 81, replyToPostNumber = replyTo, username = "jedilus")
            val plan = planPostReplyPublish(currentDetail = detail, newPost = newPost81, tailWindowSize = 20)

            assertEquals(PostReplyLandingMode.TAIL_FLOOR, plan.mode)
            assertTrue(plan.needsTailFetch)
            assertNull(plan.parentPostId)
            assertEquals(20, plan.tailFetchIds.size)
            assertEquals(1062, plan.tailFetchIds.first())
            assertEquals(1081, plan.tailFetchIds.last())
            // While tail window is fetching, posts stay #1..#20 (no premature #20 -> #81 gap!)
            assertEquals((1..20).toList(), plan.updatedDetail.posts.map { it.postNumber })
            assertEquals(1081, plan.updatedDetail.streamIds.last())

            // Success path: merging fetched #62..#81 yields clean tail window
            val fetchedTail = (62..81).map { makePost(1000 + it, it) }
            val mergedSuccess = mergeFetchedTailPostsWithFallback(
                existingPosts = plan.updatedDetail.posts,
                fetchedTailPosts = fetchedTail,
                publishedPost = newPost81
            )
            assertEquals(40, mergedSuccess.size)
            assertEquals(81, mergedSuccess.last().postNumber)

            // Network/429 failure fallback: published post #81 is STILL guaranteed present
            val mergedFallback = mergeFetchedTailPostsWithFallback(
                existingPosts = plan.updatedDetail.posts,
                fetchedTailPosts = emptyList(),
                publishedPost = newPost81
            )
            assertTrue(mergedFallback.any { it.id == 1081 })
            assertEquals(81, mergedFallback.last().postNumber)
        }
    }

    @Test
    fun replyToUnloadedParentFloorFallsBackToTailFetch() {
        val detail = makePaginatedTopic80(1..20)
        val newPost81 = makePost(id = 1081, postNumber = 81, replyToPostNumber = 45)

        val plan = planPostReplyPublish(currentDetail = detail, newPost = newPost81)

        assertEquals(PostReplyLandingMode.TAIL_FLOOR, plan.mode)
        assertNull(plan.parentPostId)
        assertTrue(plan.needsTailFetch)
        assertEquals(1081, plan.tailFetchIds.last())
    }

    @Test
    fun messageBusDuplicateDeliveryDoesNotDoubleIncrementCounts() {
        val newPost4 = makePost(id = 204, postNumber = 4, replyToPostNumber = 2)
        val detailAlreadyHasStream = TopicDetailModel(
            id = 9903,
            title = "MessageBus 竞态去重",
            categoryName = "开发调优",
            postsCount = 4,
            highestPostNumber = 4,
            posts = listOf(makePost(201, 1), makePost(202, 2, replyCount = 1), makePost(203, 3)),
            streamIds = listOf(201, 202, 203, 204)
        )

        val plan = planPostReplyPublish(
            currentDetail = detailAlreadyHasStream,
            newPost = newPost4,
            existingInlineCachedPostsProvider = { listOf(newPost4) }
        )

        assertEquals(PostReplyLandingMode.INLINE_UNDER_PARENT, plan.mode)
        assertEquals(4, plan.updatedDetail.postsCount)
        assertEquals(1, plan.updatedInlineReplyCount)
        assertEquals(listOf(1, 2, 3, 4), plan.updatedDetail.posts.map { it.postNumber })
        assertEquals(listOf(201, 202, 203, 204), plan.updatedDetail.streamIds)
    }

    @Test
    fun dynamicLazyIndexAndMiddleGapAnchorPreservation() {
        // Header only -> posts start at index 1
        assertEquals(1, readerPostsStartItemIndex(isLoading = false, postsEmpty = false, hasLoadError = false))
        // Header + error banner -> posts start at index 2
        assertEquals(2, readerPostsStartItemIndex(isLoading = false, postsEmpty = false, hasLoadError = true))

        val prevPosts = (1..20).map { makePost(1000 + it, it) } + (61..80).map { makePost(1000 + it, it) }
        val insertedGapBatch = (41..60).map { makePost(1000 + it, it) }
        val mergedPosts = ((1..20) + (41..80)).map { makePost(1000 + it, it) }

        // Resolve LazyColumn index prefers visible layout map and falls back cleanly
        assertEquals(
            21,
            resolveReaderPostLazyIndex(
                posts = prevPosts,
                targetPostId = 1061,
                postsStartIndex = 1
            )
        )
        assertEquals(
            22,
            resolveReaderPostLazyIndex(
                posts = prevPosts,
                targetPostId = 1061,
                postsStartIndex = 1,
                visibleItemIndexByKey = mapOf(1061 to 22)
            )
        )

        // When #20 (above gap) is barely peeking in at top (-380px) and #61 (below gap) starts at +20px,
        // selectBelowGapAnchor MUST skip #20 and anchor to #61!
        val visible = listOf(
            ReaderScrollAnchor(postId = 1020, scrollOffsetPx = -380),
            ReaderScrollAnchor(postId = 1061, scrollOffsetPx = 20),
            ReaderScrollAnchor(postId = 1062, scrollOffsetPx = 320)
        )
        val anchor = selectBelowGapAnchor(
            prevPosts = prevPosts,
            insertedPosts = insertedGapBatch,
            visiblePostOffsets = visible
        )
        assertNotNull(anchor)
        assertEquals(1061, anchor.postId)
        assertEquals(20, anchor.scrollOffsetPx)

        // After inserting 20 posts (#41..#60), #61 moves from index 21 -> index 41 with negated offset -20px
        val restored = resolveRestoredAnchorScrollTarget(
            mergedPosts = mergedPosts,
            anchor = anchor,
            postsStartIndex = 1
        )
        assertNotNull(restored)
        assertEquals(41, restored.itemIndex)
        assertEquals(-20, restored.scrollOffsetPx)

        // Inline footer alignment offset calculation
        assertEquals(0, computeAlignItemBottomScrollOffset(itemSizePx = 320, viewportHeightPx = 800, bottomBreathingPx = 96))
        assertEquals(296, computeAlignItemBottomScrollOffset(itemSizePx = 1000, viewportHeightPx = 800, bottomBreathingPx = 96))
    }

    @Test
    fun tailJumpWindowIgnoresWhispersStreamCountMismatchAndMergesWindowMetadata() {
        // 272-floor topic with 7 whispers/deleted posts => streamIds.size (265) < postsCount (272)
        val streamIds = (1..265).map { 6000 + it }
        assertTrue(
            shouldUseTailJumpWindow(
                targetNumber = 272,
                totalFloorCount = 272,
                exact = false,
                returnTo = null,
                streamIds = streamIds
            ),
            "Must use tail jump window even when streamIds.size < postsCount due to whispers/deleted posts"
        )
        assertFalse(shouldUseTailJumpWindow(272, 272, exact = true, returnTo = null, streamIds = streamIds))
        assertFalse(shouldUseTailJumpWindow(272, 272, exact = false, returnTo = 59, streamIds = streamIds))
        assertFalse(shouldUseTailJumpWindow(272, 272, exact = false, returnTo = null, streamIds = emptyList()))

        val current = TopicDetailModel(
            id = 9904,
            title = "合并元信息测试",
            categoryName = "开发调优",
            postsCount = 270,
            highestPostNumber = 270,
            posts = (49..68).map { makePost(6000 + it, it) },
            streamIds = (1..270).map { 6000 + it }
        )
        val freshWindow = TopicDetailModel(
            id = 9904,
            title = "合并元信息测试",
            categoryName = "开发调优",
            postsCount = 275,
            highestPostNumber = 275,
            posts = (256..275).map { makePost(6000 + it, it) },
            streamIds = (1..275).map { 6000 + it }
        )
        val merged = mergeJumpWindowDetail(
            current = current,
            window = freshWindow,
            candidates = freshWindow.posts,
            isFiltered = false
        )
        assertEquals(275, merged.streamIds.size)
        assertEquals(275, merged.postsCount)
        assertEquals(275, merged.highestPostNumber)
        assertEquals(40, merged.posts.size)
    }

    @Test
    fun middleGapDirectionAndUnconditionalBelowGapAnchorPreservation() {
        // Short #1 at top of topic (offset=+80 >= 0, size=120 => gapY=200 <= mid=460, topmostFloor=1) => MUST be fromBelow=false!
        assertFalse(
            shouldFetchMiddleGapFromBelow(
                upperItemOffsetPx = 80,
                upperItemSizePx = 120,
                viewportStartOffset = 0,
                viewportEndOffset = 920,
                topmostVisibleFloor = 1,
                upperPostNumber = 1
            )
        )
        // Scrolling DOWN from #20 toward gap at y=700 (viewport 0..800, mid=400), topmostFloor=19 => fromBelow=false
        assertFalse(
            shouldFetchMiddleGapFromBelow(
                upperItemOffsetPx = 300,
                upperItemSizePx = 400,
                viewportStartOffset = 0,
                viewportEndOffset = 800,
                topmostVisibleFloor = 19,
                upperPostNumber = 20
            )
        )
        // Scrolling UP from #253 where #20 peeks in from above top (-180..+220 <= mid=400) => fromBelow=true
        assertTrue(
            shouldFetchMiddleGapFromBelow(
                upperItemOffsetPx = -180,
                upperItemSizePx = 400,
                viewportStartOffset = 0,
                viewportEndOffset = 800,
                topmostVisibleFloor = 20,
                upperPostNumber = 20
            )
        )

        val prevPosts = (1..20).map { makePost(1000 + it, it) } + (253..272).map { makePost(1000 + it, it) }
        val insertedAbove = (69..88).map { makePost(1000 + it, it) }

        // User reading ABOVE inserted batch (#19, #20) with fromBelow=false => do NOT snap down to #253
        assertFalse(
            shouldPreserveBelowGapAnchor(
                fromBelow = false,
                prevPosts = prevPosts,
                insertedPosts = insertedAbove,
                visiblePostOffsets = listOf(
                    ReaderScrollAnchor(1019, 0),
                    ReaderScrollAnchor(1020, 320),
                    ReaderScrollAnchor(1253, 760)
                )
            )
        )
        // Stale fromBelow=false fetch completes AFTER user already jumped to #270..#272 => MUST preserve below-gap anchor!
        assertTrue(
            shouldPreserveBelowGapAnchor(
                fromBelow = false,
                prevPosts = prevPosts,
                insertedPosts = insertedAbove,
                visiblePostOffsets = listOf(
                    ReaderScrollAnchor(1270, -40),
                    ReaderScrollAnchor(1271, 260),
                    ReaderScrollAnchor(1272, 560)
                )
            )
        )
    }

    @Test
    fun inlineReplyCacheBackfillAndReadReplicaMerge() {
        // Complete inline replies => cache exact count (avoid redundant fetch)
        assertEquals(3, resolveOptimisticInlineCacheCount(updatedReplyCount = 3, mergedInlineCount = 3))
        // Missing older unloaded replies (only 1 of 5 cached) => -1 so fetchPostReplies still backfills older 4
        assertEquals(-1, resolveOptimisticInlineCacheCount(updatedReplyCount = 5, mergedInlineCount = 1))

        // Server read-replica lag omits freshly published #81 while returning updated #12, #45, #60
        val freshOptimistic81 = makePost(id = 1081, postNumber = 81, replyToPostNumber = 5, username = "jedilus")
        val stale12 = makePost(id = 1012, postNumber = 12, replyToPostNumber = 5).copy(likeCount = 0)
        val server12 = makePost(id = 1012, postNumber = 12, replyToPostNumber = 5).copy(likeCount = 9)
        val server45 = makePost(id = 1045, postNumber = 45, replyToPostNumber = 5)
        val server60 = makePost(id = 1060, postNumber = 60, replyToPostNumber = 5)

        val merged = mergeInlineReplyPosts(
            fetched = listOf(server12, server45, server60),
            existingCached = listOf(stale12, freshOptimistic81)
        )
        assertEquals(listOf(12, 45, 60, 81), merged.map { it.postNumber })
        assertEquals(9, merged.first { it.id == 1012 }.likeCount, "Server copy should update existing post fields")
        assertTrue(merged.any { it.id == 1081 }, "Freshly published optimistic reply must survive read-replica lag")
    }

    @Test
    fun contiguousJumpWindowReplacesDisjointTailStitchesOverlapAndRestoresCachedHead() {
        val streamIds = (1..500).map { 10_000 + it }
        val head = (1..20).map { makePost(10_000 + it, it) }
        val tail = (481..500).map { makePost(10_000 + it, it) }
        val baseDetail = TopicDetailModel(
            id = 9910,
            title = "长帖滑动窗口测试",
            categoryName = "开发调优",
            postsCount = 500,
            highestPostNumber = 500,
            posts = head,
            streamIds = streamIds
        )
        val cached = head.associateBy { it.id }

        // 1) Distant jump (#1..#20 -> #481..#500) must produce a strictly contiguous #481..#500 window.
        val jumped = mergeJumpWindowDetail(
            current = baseDetail,
            window = null,
            candidates = tail,
            isFiltered = false,
            replaceDisjointWindow = true,
            cachedPostsById = cached
        )
        assertEquals((481..500).toList(), jumped.posts.map { it.postNumber })
        assertEquals((1..480).map { 10_000 + it }, previousUnloadedStreamIds(jumped.streamIds, jumped.posts.map { it.id }.toSet()))

        // 2) Overlapping jump (#1..#20 -> #16..#35) stitches smoothly into #1..#35.
        val overlap = (16..35).map { makePost(10_000 + it, it) }
        val stitchedOverlap = resolveContiguousJumpWindowPosts(
            existingPosts = head,
            anchorPosts = overlap,
            streamIds = streamIds,
            cachedPostsById = cached,
            isFiltered = false
        )
        assertEquals((1..35).toList(), stitchedOverlap.map { it.postNumber })

        // 3) Scrolling up from #40 -> #21 stitches cached #1..#20 back automatically without refetching.
        val middle21to40 = (21..40).map { makePost(10_000 + it, it) }
        val stitchedHead = resolveContiguousJumpWindowPosts(
            existingPosts = (41..60).map { makePost(10_000 + it, it) },
            anchorPosts = middle21to40,
            streamIds = streamIds,
            cachedPostsById = cached,
            isFiltered = false
        )
        assertEquals((1..60).toList(), stitchedHead.map { it.postNumber })

        // 4) scrolledBackward = true forces fromBelow = true even when upper post sits inside viewport top.
        assertTrue(
            shouldFetchMiddleGapFromBelow(
                upperItemOffsetPx = 40,
                upperItemSizePx = 300,
                viewportStartOffset = 0,
                viewportEndOffset = 800,
                topmostVisibleFloor = 20,
                upperPostNumber = 20,
                scrolledBackward = true
            )
        )
    }
}
