import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, describe, expect, it, vi } from "vitest";
import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import { SmoothRefreshIcon } from "../components/SecondaryScreens";
import { HomeFeedPane } from "../components/HomeFeedPane";
import { TopicReaderPane } from "../components/TopicReaderPane";
import {
  isPostOwnedByCurrentUser,
  isPostReactionBlocked,
} from "../lib/api";
import type { PostItemModel, TopicDetailModel, TopicSummary, UserProfile } from "../lib/types";

function makeTopic(overrides: Partial<TopicSummary> = {}): TopicSummary {
  return {
    id: 501,
    title: "测试主题：清爽刷新与防误触自赞",
    slug: "test-topic-refresh-self-like",
    postsCount: 3,
    replyCount: 2,
    views: 120,
    likeCount: 5,
    highestPostNumber: 3,
    unreadPosts: 0,
    unseen: false,
    pinned: false,
    closed: false,
    archived: false,
    bookmarked: false,
    categoryId: 4,
    categoryName: "开发调优",
    categoryColorHex: "2563EB",
    tags: [],
    createdAt: "2026-12-10T08:00:00Z",
    lastPostedAt: "2026-12-10T09:00:00Z",
    originalPoster: {
      userId: 100,
      username: "alice",
      name: "Alice",
      avatarTemplate: "/user_avatar/linux.do/alice/{size}/1_2.png",
    },
    ...overrides,
  };
}

function makePost(overrides: Partial<PostItemModel> = {}): PostItemModel {
  return {
    id: 1001,
    topicId: 501,
    postNumber: 1,
    userId: 100,
    username: "alice",
    displayName: "Alice",
    avatarTemplate: "/user_avatar/linux.do/alice/{size}/1_2.png",
    trustLevel: 3,
    isModerator: false,
    isAdmin: false,
    createdAt: "2026-12-10T08:00:00Z",
    cookedHtml: "<p>这是我的测试主帖</p>",
    replyCount: 0,
    likeCount: 2,
    liked: false,
    currentUserReaction: null,
    reactions: [{ id: "heart", count: 2 }],
    boosts: [],
    polls: [],
    bookmarked: false,
    canEdit: true,
    canDelete: false,
    acceptedAnswer: false,
    canAcceptAnswer: false,
    ...overrides,
  };
}

describe("Refresh button feedback & upfront self-like guard", () => {
  let root: Root | null = null;
  let host: HTMLDivElement | null = null;

  const mount = (node: React.ReactElement) => {
    host = document.createElement("div");
    document.body.appendChild(host);
    root = createRoot(host);
    act(() => {
      root!.render(node);
    });
    return host;
  };

  afterEach(() => {
    vi.useRealTimers();
    if (root) {
      act(() => {
        root!.unmount();
      });
      root = null;
    }
    if (host) {
      host.remove();
      host = null;
    }
    clearMocks();
  });

  it("SmoothRefreshIcon shows brief checkmark after successful refresh and skips checkmark on failure", () => {
    vi.useFakeTimers();
    const container = mount(
      React.createElement(SmoothRefreshIcon, { spinning: false, doneDurationMs: 1100 })
    );
    expect(container.querySelector('[data-refresh-state="idle"]')).toBeTruthy();

    // Start spinning
    act(() => {
      root!.render(
        React.createElement(SmoothRefreshIcon, { spinning: true, doneDurationMs: 1100 })
      );
    });
    expect(container.querySelector('[data-refresh-state="spinning"]')).toBeTruthy();
    expect(container.querySelector('[data-refresh-done="1"]')).toBeNull();

    // Finish cleanly -> checkmark displays
    act(() => {
      root!.render(
        React.createElement(SmoothRefreshIcon, {
          spinning: false,
          failed: false,
          doneDurationMs: 1100,
        })
      );
    });
    expect(container.querySelector('[data-refresh-done="1"]')).toBeTruthy();
    expect(container.querySelector('[data-refresh-state="done"]')).toBeTruthy();

    // After duration elapses -> returns to idle refresh icon
    act(() => {
      vi.advanceTimersByTime(1150);
    });
    expect(container.querySelector('[data-refresh-done="1"]')).toBeNull();
    expect(container.querySelector('[data-refresh-state="idle"]')).toBeTruthy();

    // Failed refresh -> never shows checkmark
    act(() => {
      root!.render(
        React.createElement(SmoothRefreshIcon, {
          spinning: true,
          failed: false,
          doneDurationMs: 1100,
        })
      );
    });
    act(() => {
      root!.render(
        React.createElement(SmoothRefreshIcon, {
          spinning: false,
          failed: true,
          doneDurationMs: 1100,
        })
      );
    });
    expect(container.querySelector('[data-refresh-done="1"]')).toBeNull();
    expect(container.querySelector('[data-refresh-state="idle"]')).toBeTruthy();

    // resetKey clears active checkmark immediately
    act(() => {
      root!.render(
        React.createElement(SmoothRefreshIcon, {
          spinning: true,
          failed: false,
          resetKey: 1,
          doneDurationMs: 1100,
        })
      );
    });
    act(() => {
      root!.render(
        React.createElement(SmoothRefreshIcon, {
          spinning: false,
          failed: false,
          resetKey: 1,
          doneDurationMs: 1100,
        })
      );
    });
    expect(container.querySelector('[data-refresh-done="1"]')).toBeTruthy();

    act(() => {
      root!.render(
        React.createElement(SmoothRefreshIcon, {
          spinning: false,
          failed: false,
          resetKey: 2,
          doneDurationMs: 1100,
        })
      );
    });
    expect(container.querySelector('[data-refresh-done="1"]')).toBeNull();
  });

  it("HomeFeedPane omits the floating '正在刷新' overlay and transitions top refresh icon to checkmark on completion", () => {
    vi.useFakeTimers();
    const topic = makeTopic();
    const renderFeed = (isLoading: boolean, errorMessage: string | null = null) =>
      React.createElement(HomeFeedPane, {
        topics: [topic],
        categories: [],
        currentSort: "latest",
        topPeriod: "daily",
        selectedCategoryId: null,
        selectedTag: null,
        selectedTopicId: null,
        isAuthorized: true,
        currentUser: {
          userId: 100,
          username: "alice",
          displayName: "Alice",
          avatarTemplate: "",
          trustLevel: 3,
        },
        unreadNotificationCount: 0,
        pendingNewCount: 0,
        isLoading,
        isLoadingMore: false,
        hasMore: false,
        errorMessage,
        loadMoreError: null,
        isCompact: false,
        readFloors: {},
        onSelectSort: () => {},
        onSelectTopPeriod: () => {},
        onSelectCategory: () => {},
        onSelectTag: () => {},
        onSelectTopic: () => {},
        onRefresh: () => {},
        onApplyPendingNew: () => {},
        onLoadMore: () => {},
        onToggleCompact: () => {},
        onOpenNotifications: () => {},
        onOpenAuth: () => {},
        onTriggerVerify: () => {},
      });

    const container = mount(renderFeed(true));
    // Must NOT show the centered floating "正在刷新" status pill
    expect(container.textContent).not.toContain("正在刷新");
    expect(container.querySelector('[data-refresh-state="spinning"]')).toBeTruthy();

    // Refresh completes cleanly -> top button briefly shows checkmark
    act(() => {
      root!.render(renderFeed(false, null));
    });
    expect(container.querySelector('[data-refresh-done="1"]')).toBeTruthy();

    act(() => {
      vi.advanceTimersByTime(1250);
    });
    expect(container.querySelector('[data-refresh-done="1"]')).toBeNull();
  });

  it("evaluates ownership and reaction blocking policy across yours/userId/username/deleted/archived/canLike", () => {
    const me: UserProfile = {
      userId: 100,
      username: "Alice",
      displayName: "Alice",
      avatarTemplate: "",
      trustLevel: 3,
    };
    const otherPost = makePost({ id: 2002, userId: 200, username: "bob", yours: false, canLike: true });
    const ownByYoursOnly = makePost({ id: 2003, userId: 999, username: "unknown", yours: true });
    const ownByCaseUsername = makePost({ id: 2004, userId: undefined, username: "alice", yours: false });

    expect(isPostOwnedByCurrentUser(ownByYoursOnly, null)).toBe(true);
    expect(isPostOwnedByCurrentUser(ownByCaseUsername, me)).toBe(true);
    expect(isPostOwnedByCurrentUser(otherPost, me)).toBe(false);

    expect(isPostReactionBlocked({ post: ownByYoursOnly, currentUser: null })).toBe(true);
    expect(isPostReactionBlocked({ post: otherPost, currentUser: me })).toBe(false);
    expect(isPostReactionBlocked({ post: { ...otherPost, isDeletedTombstone: true }, currentUser: me })).toBe(true);
    expect(isPostReactionBlocked({ post: { ...otherPost, isSmallAction: true }, currentUser: me })).toBe(true);
    expect(isPostReactionBlocked({ post: otherPost, currentUser: me, topicArchived: true })).toBe(true);
    expect(isPostReactionBlocked({ post: { ...otherPost, canLike: false, liked: false }, currentUser: me })).toBe(true);
    // Already-liked post can still be un-liked even when Discourse sets can_act=false
    expect(isPostReactionBlocked({ post: { ...otherPost, canLike: false, liked: true }, currentUser: me })).toBe(false);
  });

  it("TopicReaderPane disables own-post heart, reaction chips, and own inline-reply heart with zero IPC calls", () => {
    mockWindows("main");
    const ipcCalls: string[] = [];
    mockIPC((cmd) => {
      ipcCalls.push(cmd);
      return {};
    });

    const me: UserProfile = {
      userId: 100,
      username: "alice",
      displayName: "Alice",
      avatarTemplate: "",
      trustLevel: 3,
    };
    const ownPost = makePost({
      id: 1001,
      postNumber: 1,
      userId: 100,
      username: "alice",
      yours: true,
      replyCount: 1,
      reactions: [{ id: "heart", count: 3 }],
    });
    const otherPost = makePost({
      id: 1002,
      postNumber: 2,
      userId: 200,
      username: "bob",
      displayName: "Bob",
      yours: false,
      canLike: true,
      replyToPostNumber: 1,
      reactions: [{ id: "heart", count: 1 }],
    });
    const ownChildReply = makePost({
      id: 1003,
      postNumber: 3,
      userId: 100,
      username: "alice",
      yours: true,
      replyToPostNumber: 2,
      cookedHtml: "<p>我自己的回复</p>",
      reactions: [],
      likeCount: 0,
    });
    const summary = makeTopic();
    const detail: TopicDetailModel = {
      id: summary.id,
      title: summary.title,
      postsCount: 3,
      views: 120,
      likeCount: 4,
      highestPostNumber: 3,
      closed: false,
      archived: false,
      bookmarked: false,
      notificationLevel: 1,
      hasSummary: false,
      categoryId: 4,
      categoryName: "开发调优",
      categoryColorHex: "2563EB",
      tags: [],
      opUsername: "alice",
      streamIds: [1001, 1002, 1003],
      posts: [ownPost, otherPost, ownChildReply],
    };

    const container = mount(
      React.createElement(TopicReaderPane, {
        summary,
        detail,
        isLoading: false,
        errorMessage: null,
        targetFloor: null,
        targetJumpNonce: 0,
        onlyOpFilter: false,
        isAuthorized: true,
        currentUser: me,
        showBackButton: false,
        onBack: () => {},
        onRefresh: () => {},
        onToggleOnlyOp: () => {},
        onAppendPosts: () => {},
        onOpenComposer: () => {},
        onInspectUser: () => {},
        onOpenImageLightbox: () => {},
        onNavigateTopicLink: () => {},
        onRequestGuestLogin: () => {},
        onTriggerVerify: () => {},
        onFloorSeen: () => {},
      })
    );

    const ownHeartBtn = container.querySelector<HTMLButtonElement>('[data-post-like-btn="1"]');
    const ownReactionChip = container.querySelector<HTMLButtonElement>('[data-post-reaction-chip="1:heart"]');
    const otherHeartBtn = container.querySelector<HTMLButtonElement>('[data-post-like-btn="2"]');
    const otherReactionChip = container.querySelector<HTMLButtonElement>('[data-post-reaction-chip="2:heart"]');

    expect(ownHeartBtn).toBeTruthy();
    expect(ownHeartBtn!.disabled).toBe(true);
    expect(ownReactionChip).toBeTruthy();
    expect(ownReactionChip!.disabled).toBe(true);

    expect(otherHeartBtn).toBeTruthy();
    expect(otherHeartBtn!.disabled).toBe(false);
    expect(otherReactionChip).toBeTruthy();
    expect(otherReactionChip!.disabled).toBe(false);

    const beforeClicks = ipcCalls.filter((c) => c.includes("react") || c.includes("http_request")).length;
    act(() => {
      ownHeartBtn!.click();
      ownReactionChip!.click();
    });
    const afterClicks = ipcCalls.filter((c) => c.includes("react") || c.includes("http_request")).length;
    expect(afterClicks).toBe(beforeClicks);
    expect(container.textContent).not.toContain("You are not allowed");

    // Expand floor #2 replies to expose own child reply (#3, id=1003) and verify its heart button is disabled
    const floor2El = container.querySelector('[data-floor="2"]')!;
    const expandReplyBtn = Array.from(floor2El.querySelectorAll("button")).find((btn) =>
      btn.textContent?.includes("1 条回复")
    );
    expect(expandReplyBtn).toBeTruthy();
    act(() => {
      expandReplyBtn!.click();
    });
    const ownChildLikeBtn = container.querySelector<HTMLButtonElement>('[data-reply-like-btn="1003"]');
    expect(ownChildLikeBtn).toBeTruthy();
    expect(ownChildLikeBtn!.disabled).toBe(true);
    act(() => {
      ownChildLikeBtn!.click();
    });
    const afterChildClick = ipcCalls.filter((c) => c.includes("react") || c.includes("http_request")).length;
    expect(afterChildClick).toBe(beforeClicks);
  });
});
