package do_.linux.lindo.core.model

/**
 * Unified landing target after publishing a reply in a topic:
 * - [INLINE_UNDER_PARENT]: Reply targets floor `#K` (`K >= 2`) and `#K` is currently loaded;
 *   land directly on the newly published inline child reply under `#K` (auto-expanded & highlighted)
 *   without creating an artificial `#20 -> #81` middle gap on paginated topics.
 * - [TAIL_FLOOR]: Reply targets the topic / OP `#1`, or parent `#K` is not in the loaded window;
 *   land cleanly on the newly published bottom floor `#N` (fetching the real tail window first when
 *   paginated so `#N` never drops across an unanchored middle gap).
 */
enum class PostReplyLandingMode {
    INLINE_UNDER_PARENT,
    TAIL_FLOOR
}

data class PostReplyPublishPlan(
    val mode: PostReplyLandingMode,
    val updatedDetail: TopicDetailModel,
    val effectivePublishedPost: PostItemModel,
    val parentPostId: Int? = null,
    val parentPostNumber: Int? = null,
    val updatedInlineReplyCount: Int? = null,
    val mergedInlineReplies: List<PostItemModel> = emptyList(),
    val tailFetchIds: List<Int> = emptyList(),
    val needsTailFetch: Boolean = false
)

data class ReaderScrollAnchor(
    val postId: Int,
    val scrollOffsetPx: Int
)

data class ResolvedScrollTarget(
    val itemIndex: Int,
    val scrollOffsetPx: Int
)

/**
 * Resolves the batch of stream IDs to fetch for the real tail window ending at [newPostId]
 * (typically up to [tailWindowSize] = 20 posts), excluding posts already loaded in memory.
 */
fun resolvePostReplyTailFetchIds(
    updatedStreamIds: List<Int>,
    newPostId: Int,
    loadedIds: Set<Int>,
    tailWindowSize: Int = 20
): List<Int> {
    if (updatedStreamIds.isEmpty() || tailWindowSize <= 0) return emptyList()
    val tailSlice = updatedStreamIds.takeLast(tailWindowSize).filterNot { it in loadedIds }
    return if (newPostId > 0 && newPostId !in loadedIds && newPostId !in tailSlice) {
        tailSlice + newPostId
    } else {
        tailSlice
    }
}

/**
 * Merges a fetched tail window into [existingPosts], guaranteeing [publishedPost] is present
 * even if the tail fetch failed, hit 429, or returned a read-replica response missing it.
 */
fun mergeFetchedTailPostsWithFallback(
    existingPosts: List<PostItemModel>,
    fetchedTailPosts: List<PostItemModel>,
    publishedPost: PostItemModel
): List<PostItemModel> {
    val withTail = mergeTopicPosts(existingPosts, fetchedTailPosts)
    val alreadyMerged = fetchedTailPosts.any { it.id == publishedPost.id } ||
        withTail.any { it.id == publishedPost.id }
    return if (alreadyMerged) {
        withTail
    } else {
        mergeTopicPosts(withTail, listOf(publishedPost))
    }
}

/**
 * Pure state-transition planner for publishing a reply into [currentDetail].
 *
 * Callers should restore `cachedAllDetail` first when leaving `ONLY_OP` / `SUMMARY` filter mode,
 * then pass the resulting ALL-mode detail here.
 */
fun planPostReplyPublish(
    currentDetail: TopicDetailModel,
    newPost: PostItemModel,
    requestedReplyToPostNumber: Int? = null,
    existingInlineCachedPostsProvider: (parentPostId: Int) -> List<PostItemModel> = { emptyList() },
    tailWindowSize: Int = 20
): PostReplyPublishPlan {
    val normalizedNewPost = if (
        newPost.replyToPostNumber == null &&
        requestedReplyToPostNumber != null &&
        requestedReplyToPostNumber >= 2
    ) {
        newPost.copy(replyToPostNumber = requestedReplyToPostNumber)
    } else {
        newPost
    }

    val loadedIds = currentDetail.posts.map { it.id }.toSet()
    val afterTailBeforePublish = afterTailUnloadedStreamIds(
        streamIds = currentDetail.streamIds,
        posts = currentDetail.posts,
        loadedIds = loadedIds
    ).filterNot { it == normalizedNewPost.id }
    val atTrueTail = afterTailBeforePublish.isEmpty()

    val alreadyInStream = normalizedNewPost.id > 0 && normalizedNewPost.id in currentDetail.streamIds
    val alreadyInPosts = currentDetail.posts.any { it.id == normalizedNewPost.id }
    val updatedStreamIds = if (currentDetail.streamIds.isNotEmpty() && normalizedNewPost.id > 0 && !alreadyInStream) {
        currentDetail.streamIds + normalizedNewPost.id
    } else {
        currentDetail.streamIds
    }
    val updatedPostsCount = if (alreadyInStream || alreadyInPosts) {
        maxOf(currentDetail.postsCount, updatedStreamIds.size)
    } else {
        maxOf(currentDetail.postsCount + 1, updatedStreamIds.size)
    }
    val updatedHighest = maxOf(
        currentDetail.highestPostNumber ?: 0,
        normalizedNewPost.postNumber,
        updatedPostsCount
    )

    val replyToNum = normalizedNewPost.replyToPostNumber
    val parentPost = if (replyToNum != null && replyToNum >= 2) {
        currentDetail.posts.firstOrNull { it.postNumber == replyToNum }
    } else {
        null
    }

    if (parentPost != null) {
        val localChildren = currentDetail.posts.filter { it.replyToPostNumber == parentPost.postNumber }
        val prevCached = existingInlineCachedPostsProvider(parentPost.id)
        val existingInline = (localChildren + prevCached).distinctBy { it.id }
        val replyAlreadyCounted = existingInline.any { it.id == normalizedNewPost.id }
        val mergedInlineReplies = (existingInline + normalizedNewPost)
            .associateBy { it.id }
            .values
            .sortedBy { it.postNumber }
        val updatedReplyCount = maxOf(
            if (replyAlreadyCounted) parentPost.replyCount else parentPost.replyCount + 1,
            mergedInlineReplies.size
        )

        val postsWithUpdatedParent = currentDetail.posts.map { post ->
            if (post.id == parentPost.id) post.copy(replyCount = updatedReplyCount) else post
        }
        // Only append to `detail.posts` when already at the true tail; on paginated topics
        // (e.g. viewing #1..#20 of 80 posts), do NOT insert #81 across a 60-post unloaded gap!
        val finalPosts = if (atTrueTail) {
            mergeTopicPosts(postsWithUpdatedParent, listOf(normalizedNewPost))
        } else {
            postsWithUpdatedParent
        }

        return PostReplyPublishPlan(
            mode = PostReplyLandingMode.INLINE_UNDER_PARENT,
            updatedDetail = currentDetail.copy(
                postsCount = updatedPostsCount,
                highestPostNumber = updatedHighest,
                posts = finalPosts,
                streamIds = updatedStreamIds,
                viewerParticipated = true
            ),
            effectivePublishedPost = normalizedNewPost,
            parentPostId = parentPost.id,
            parentPostNumber = parentPost.postNumber,
            updatedInlineReplyCount = updatedReplyCount,
            mergedInlineReplies = mergedInlineReplies,
            tailFetchIds = emptyList(),
            needsTailFetch = false
        )
    }

    // Case 2: Reply to topic / OP #1 (or parent floor #K not currently loaded).
    if (atTrueTail) {
        val finalPosts = mergeTopicPosts(currentDetail.posts, listOf(normalizedNewPost))
        return PostReplyPublishPlan(
            mode = PostReplyLandingMode.TAIL_FLOOR,
            updatedDetail = currentDetail.copy(
                postsCount = updatedPostsCount,
                highestPostNumber = updatedHighest,
                posts = finalPosts,
                streamIds = updatedStreamIds,
                viewerParticipated = true
            ),
            effectivePublishedPost = normalizedNewPost,
            tailFetchIds = emptyList(),
            needsTailFetch = false
        )
    }

    val tailFetchIds = resolvePostReplyTailFetchIds(
        updatedStreamIds = updatedStreamIds,
        newPostId = normalizedNewPost.id,
        loadedIds = loadedIds,
        tailWindowSize = tailWindowSize
    )
    // Keep existing posts intact while tail window loads (never create an unanchored #20 -> #81 gap);
    // if streamIds couldn't provide a batch (e.g. empty stream), merge directly as fallback.
    val immediatePosts = if (tailFetchIds.isEmpty()) {
        mergeTopicPosts(currentDetail.posts, listOf(normalizedNewPost))
    } else {
        currentDetail.posts
    }
    return PostReplyPublishPlan(
        mode = PostReplyLandingMode.TAIL_FLOOR,
        updatedDetail = currentDetail.copy(
            postsCount = updatedPostsCount,
            highestPostNumber = updatedHighest,
            posts = immediatePosts,
            streamIds = updatedStreamIds,
            viewerParticipated = true
        ),
        effectivePublishedPost = normalizedNewPost,
        tailFetchIds = tailFetchIds,
        needsTailFetch = tailFetchIds.isNotEmpty()
    )
}

/**
 * Number of LazyColumn items emitted strictly before `itemsIndexed(posts)`.
 * Accounts for the always-present topic header and any conditional loading/error slot.
 */
fun readerPostsStartItemIndex(
    isLoading: Boolean,
    postsEmpty: Boolean,
    hasLoadError: Boolean
): Int {
    var count = 1 // header_${summary.id}
    if (isLoading && postsEmpty) {
        count += 1 // topic_loading_center
    } else if (!isLoading && hasLoadError) {
        count += 1 // topic_load_error
    }
    return count
}

/**
 * Resolves the exact LazyColumn item index for [targetPostId].
 * Prefers a live layout match when the item is already visible; falls back to
 * `postsStartIndex + posts.indexOfFirst { it.id == targetPostId }`.
 */
fun resolveReaderPostLazyIndex(
    posts: List<PostItemModel>,
    targetPostId: Int,
    postsStartIndex: Int,
    visibleItemIndexByKey: Map<Any, Int> = emptyMap()
): Int? {
    visibleItemIndexByKey[targetPostId]?.let { return it }
    val postIdx = posts.indexOfFirst { it.id == targetPostId }
    if (postIdx < 0) return null
    return postsStartIndex + postIdx
}

/**
 * Computes the `scrollOffset` within a post item so its bottom edge (where inline replies sit)
 * lands cleanly above the bottom bar with [bottomBreathingPx] clearance.
 */
fun computeAlignItemBottomScrollOffset(
    itemSizePx: Int,
    viewportHeightPx: Int,
    bottomBreathingPx: Int
): Int = (itemSizePx - viewportHeightPx + bottomBreathingPx).coerceAtLeast(0)

/**
 * Selects the best visible post anchor to keep visually pinned when inserting [insertedPosts]
 * above the user's current position (`fromBelow = true` middle-gap fill or earlier-page prepend).
 *
 * Specifically chooses the first visible post whose `postNumber` is strictly greater than the
 * maximum inserted `postNumber` so a post peeking in from ABOVE the gap is never picked by mistake.
 */
fun selectBelowGapAnchor(
    prevPosts: List<PostItemModel>,
    insertedPosts: List<PostItemModel>,
    visiblePostOffsets: List<ReaderScrollAnchor>
): ReaderScrollAnchor? {
    if (insertedPosts.isEmpty() || visiblePostOffsets.isEmpty()) return null
    val maxInsertedFloor = insertedPosts.maxOf { it.postNumber }
    val floorById = prevPosts.associate { it.id to it.postNumber }
    return visiblePostOffsets.firstOrNull { anchor ->
        val floor = floorById[anchor.postId]
        floor != null && floor > maxInsertedFloor
    }
}

/**
 * Resolves the post-merge `LazyListState.scrollToItem(itemIndex, scrollOffsetPx)` arguments
 * needed to keep [anchor] at the exact same pixel offset on screen.
 */
fun resolveRestoredAnchorScrollTarget(
    mergedPosts: List<PostItemModel>,
    anchor: ReaderScrollAnchor,
    postsStartIndex: Int
): ResolvedScrollTarget? {
    val newPostIdx = mergedPosts.indexOfFirst { it.id == anchor.postId }
    if (newPostIdx < 0) return null
    return ResolvedScrollTarget(
        itemIndex = postsStartIndex + newPostIdx,
        scrollOffsetPx = -anchor.scrollOffsetPx
    )
}

/**
 * Whether jumping to [targetNumber] should directly use the topic's `streamIds` tail window
 * (`末楼`) instead of calling `fetchTopicDetail(..., targetPostNumber)`.
 *
 * Intentionally does NOT require `streamIds.size >= postsCount`, because topics with whispers,
 * staff actions, or deleted posts routinely have `streamIds.size < postsCount`.
 */
fun shouldUseTailJumpWindow(
    targetNumber: Int,
    totalFloorCount: Int,
    exact: Boolean,
    returnTo: Int?,
    streamIds: List<Int>
): Boolean = targetNumber >= totalFloorCount && !exact && returnTo == null && streamIds.isNotEmpty()

/**
 * Builds a contiguous post window around [anchorPosts] along [streamIds], stitching any
 * adjacent cached/existing posts while dropping disjoint far-away windows so scrolling backward
 * from a jumped-to tail (`#481..#500`) hits a hard top edge instead of slipping across a tiny
 * gap placeholder into `#1..#20`.
 */
fun resolveContiguousJumpWindowPosts(
    existingPosts: List<PostItemModel>,
    anchorPosts: List<PostItemModel>,
    streamIds: List<Int>,
    cachedPostsById: Map<Int, PostItemModel> = emptyMap(),
    isFiltered: Boolean = false
): List<PostItemModel> {
    if (anchorPosts.isEmpty()) return existingPosts
    if (isFiltered || streamIds.isEmpty()) return mergeTopicPosts(existingPosts, anchorPosts)
    val pool = HashMap<Int, PostItemModel>(cachedPostsById.size + existingPosts.size + anchorPosts.size)
    cachedPostsById.forEach { (id, p) -> pool[id] = p }
    existingPosts.forEach { pool[it.id] = it }
    anchorPosts.forEach { pool[it.id] = it }
    val indexById = HashMap<Int, Int>(streamIds.size)
    streamIds.forEachIndexed { idx, id -> indexById[id] = idx }
    var minIdx = Int.MAX_VALUE
    var maxIdx = Int.MIN_VALUE
    for (p in anchorPosts) {
        val idx = indexById[p.id] ?: continue
        if (idx < minIdx) minIdx = idx
        if (idx > maxIdx) maxIdx = idx
    }
    if (minIdx == Int.MAX_VALUE) return mergeTopicPosts(existingPosts, anchorPosts)
    var start = minIdx
    while (start > 0 && pool.containsKey(streamIds[start - 1])) start--
    var end = maxIdx
    while (end < streamIds.lastIndex && pool.containsKey(streamIds[end + 1])) end++
    val selected = LinkedHashMap<Int, PostItemModel>(end - start + 1 + anchorPosts.size)
    for (i in start..end) {
        val p = pool[streamIds[i]]
        if (p != null) selected[p.id] = p
    }
    for (p in anchorPosts) {
        if (!indexById.containsKey(p.id)) selected[p.id] = p
    }
    return selected.values.sortedBy { it.postNumber }
}

/**
 * Merges a fetched floor-jump window into [current] without dropping newer `streamIds`,
 * `postsCount`, or `highestPostNumber` returned by Discourse.
 */
fun mergeJumpWindowDetail(
    current: TopicDetailModel,
    window: TopicDetailModel?,
    candidates: List<PostItemModel>,
    isFiltered: Boolean,
    replaceDisjointWindow: Boolean = false,
    cachedPostsById: Map<Int, PostItemModel> = emptyMap()
): TopicDetailModel {
    val mergedStreamIds = when {
        window == null -> current.streamIds
        !isFiltered && window.streamIds.isNotEmpty() && window.streamIds.size >= current.streamIds.size -> window.streamIds
        isFiltered && window.streamIds.isNotEmpty() -> window.streamIds
        else -> current.streamIds
    }
    val mergedPosts = if (replaceDisjointWindow) {
        resolveContiguousJumpWindowPosts(
            existingPosts = current.posts,
            anchorPosts = candidates,
            streamIds = mergedStreamIds,
            cachedPostsById = cachedPostsById,
            isFiltered = isFiltered
        )
    } else {
        mergeTopicPosts(current.posts, candidates)
    }
    if (window == null) {
        return current.copy(posts = mergedPosts)
    }
    val mergedPostsCount = maxOf(current.postsCount, window.postsCount)
    val mergedHighest = maxOf(
        current.highestPostNumber ?: 0,
        window.highestPostNumber ?: 0,
        mergedPosts.maxOfOrNull { it.postNumber } ?: 0
    )
    return current.copy(
        posts = mergedPosts,
        streamIds = mergedStreamIds,
        postsCount = mergedPostsCount,
        highestPostNumber = mergedHighest
    )
}

/**
 * Decides whether a middle-gap batch between `upperPost` and `lowerPost` should fetch from the
 * BOTTOM of the gap (`takeLast(20)`, user reading below the gap and scrolling up) or from the
 * TOP (`take(20)`, user reading above the gap and scrolling down).
 */
fun shouldFetchMiddleGapFromBelow(
    upperItemOffsetPx: Int?,
    upperItemSizePx: Int?,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    topmostVisibleFloor: Int?,
    upperPostNumber: Int,
    scrolledBackward: Boolean = false
): Boolean {
    if (topmostVisibleFloor != null && topmostVisibleFloor > upperPostNumber) {
        return true
    }
    if (scrolledBackward) {
        return true
    }
    if (upperItemOffsetPx == null || upperItemSizePx == null) {
        return topmostVisibleFloor == null || topmostVisibleFloor > upperPostNumber
    }
    if (upperItemOffsetPx >= viewportStartOffset) {
        return false
    }
    val gapY = upperItemOffsetPx + upperItemSizePx
    val viewportMid = viewportStartOffset + (viewportEndOffset - viewportStartOffset) / 2
    return gapY <= viewportMid
}

/**
 * Determines at merge time whether a middle-gap merge MUST preserve a below-gap scroll anchor.
 * Returns `true` whenever [fromBelow] is true OR the topmost visible post in the viewport is
 * ALREADY strictly below the newly inserted batch (e.g., user jumped to `末楼` while an older
 * `fromBelow = false` middle-gap fetch was still in flight!).
 */
fun shouldPreserveBelowGapAnchor(
    fromBelow: Boolean,
    prevPosts: List<PostItemModel>,
    insertedPosts: List<PostItemModel>,
    visiblePostOffsets: List<ReaderScrollAnchor>
): Boolean {
    if (insertedPosts.isEmpty() || visiblePostOffsets.isEmpty()) return false
    if (fromBelow) return true
    val maxInsertedFloor = insertedPosts.maxOf { it.postNumber }
    val floorById = prevPosts.associate { it.id to it.postNumber }
    val topmostVisibleFloor = visiblePostOffsets.firstNotNullOfOrNull { floorById[it.postId] }
    return topmostVisibleFloor != null && topmostVisibleFloor > maxInsertedFloor
}

/**
 * Returns the cached `count` to store in `inlineReplyCache` after an optimistic publish:
 * stores [updatedReplyCount] only when [mergedInlineCount] already accounts for every reply
 * under the parent floor; otherwise stores `-1` so `PostInlineChildRepliesSection` still
 * backfills older unloaded replies in the background.
 */
fun resolveOptimisticInlineCacheCount(
    updatedReplyCount: Int,
    mergedInlineCount: Int
): Int = if (mergedInlineCount >= updatedReplyCount) updatedReplyCount else -1

/**
 * Merges server-fetched inline replies with previously cached optimistic replies:
 * server entries override stale fields for matching IDs, while freshly published optimistic
 * replies missing from a lagging read-replica response are preserved.
 */
fun mergeInlineReplyPosts(
    fetched: List<PostItemModel>,
    existingCached: List<PostItemModel>
): List<PostItemModel> =
    (existingCached + fetched)
        .associateBy { it.id }
        .values
        .sortedBy { it.postNumber }

/**
 * Determines whether a leaf reply floor should be hidden from the top-level post stream
 * because its loaded parent floor (#2+) currently displays it inside an expanded inline-reply block.
 */
fun shouldHideInlinedChildFloor(
    post: PostItemModel,
    flatPostStreamLayout: Boolean,
    filtered: Boolean,
    expandedParentIds: Set<Int>,
    parentPostByFloor: Map<Int, PostItemModel>,
    localChildCountByFloor: Map<Int, Int>,
    renderedInlineReplyIdsByParent: Map<Int, Set<Int>>,
    activeJumpFloors: Set<Int>
): Boolean {
    if (flatPostStreamLayout || filtered) return false
    if (post.isSmallAction) return false
    val parentFloor = post.replyToPostNumber ?: return false
    if (parentFloor <= 1) return false
    if (post.replyCount > 0 || (localChildCountByFloor[post.postNumber] ?: 0) > 0) return false
    if (post.postNumber in activeJumpFloors) return false
    val parent = parentPostByFloor[parentFloor] ?: return false
    if (parent.id !in expandedParentIds) return false
    val inlineIds = renderedInlineReplyIdsByParent[parent.id] ?: return false
    return post.id in inlineIds
}

