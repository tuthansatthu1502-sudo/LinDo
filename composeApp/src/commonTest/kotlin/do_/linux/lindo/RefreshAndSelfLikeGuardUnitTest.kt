package do_.linux.lindo

import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.ui.isPostOwnedByAccount
import do_.linux.lindo.ui.isPostReactionBlocked
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RefreshAndSelfLikeGuardUnitTest {

    private fun samplePost(
        id: Int = 101,
        userId: Int = 42,
        username: String = "alice",
        yours: Boolean = false,
        canLike: Boolean = true,
        isSmallAction: Boolean = false
    ) = PostItemModel(
        id = id,
        postNumber = 1,
        userId = userId,
        username = username,
        yours = yours,
        canLike = canLike,
        isSmallAction = isSmallAction
    )

    @Test
    fun detectsOwnPostFromYoursFlagUserIdOrUsernameCaseInsensitive() {
        assertTrue(
            isPostOwnedByAccount(
                post = samplePost(userId = 999, username = "other", yours = true),
                accountId = null,
                accountUsername = null
            )
        )
        assertTrue(
            isPostOwnedByAccount(
                post = samplePost(userId = 42, username = "alice"),
                accountId = 42,
                accountUsername = "different"
            )
        )
        assertTrue(
            isPostOwnedByAccount(
                post = samplePost(userId = 0, username = "Alice"),
                accountId = null,
                accountUsername = "alice"
            )
        )
        assertFalse(
            isPostOwnedByAccount(
                post = samplePost(userId = 88, username = "bob", yours = false),
                accountId = 42,
                accountUsername = "alice"
            )
        )
    }

    @Test
    fun blocksReactionsForOwnDeletedArchivedSmallActionOrNonLikeablePosts() {
        val otherPost = samplePost(userId = 88, username = "bob", yours = false, canLike = true)

        assertFalse(
            isPostReactionBlocked(
                post = otherPost,
                accountId = 42,
                accountUsername = "alice",
                isDeletedPost = false,
                isTopicArchived = false,
                hasMyReaction = false
            )
        )
        assertTrue(
            isPostReactionBlocked(
                post = samplePost(userId = 88, username = "bob", yours = true),
                accountId = 42,
                accountUsername = "alice",
                isDeletedPost = false,
                isTopicArchived = false,
                hasMyReaction = false
            )
        )
        assertTrue(
            isPostReactionBlocked(
                post = otherPost,
                accountId = 42,
                accountUsername = "alice",
                isDeletedPost = true,
                isTopicArchived = false,
                hasMyReaction = false
            )
        )
        assertTrue(
            isPostReactionBlocked(
                post = otherPost.copy(isSmallAction = true),
                accountId = 42,
                accountUsername = "alice",
                isDeletedPost = false,
                isTopicArchived = false,
                hasMyReaction = false
            )
        )
        assertTrue(
            isPostReactionBlocked(
                post = otherPost,
                accountId = 42,
                accountUsername = "alice",
                isDeletedPost = false,
                isTopicArchived = true,
                hasMyReaction = false
            )
        )
        assertTrue(
            isPostReactionBlocked(
                post = otherPost.copy(canLike = false),
                accountId = 42,
                accountUsername = "alice",
                isDeletedPost = false,
                isTopicArchived = false,
                hasMyReaction = false
            )
        )
        // Already reacted post remains interactive for undo when not own/deleted/archived
        assertFalse(
            isPostReactionBlocked(
                post = otherPost.copy(canLike = false),
                accountId = 42,
                accountUsername = "alice",
                isDeletedPost = false,
                isTopicArchived = false,
                hasMyReaction = true
            )
        )
    }
}
