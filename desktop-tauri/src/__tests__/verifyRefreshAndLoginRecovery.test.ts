// @vitest-environment jsdom
import fs from "node:fs";
import path from "node:path";
import React, { act } from "react";
import { createRoot } from "react-dom/client";
import { describe, expect, it, vi } from "vitest";
import { HomeFeedPane } from "../components/HomeFeedPane";
import { TopicReaderPane } from "../components/TopicReaderPane";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

describe("Quick refresh button alongside 去验证 & login splash grace window", () => {
  it("renders a direct retry/refresh button beside 去验证 on HomeFeedPane for ordinary verification prompts", () => {
    const onTriggerVerify = vi.fn();
    const onRefresh = vi.fn();
    const node = document.createElement("div");
    document.body.appendChild(node);
    const root = createRoot(node);

    try {
      act(() => {
        root.render(
          React.createElement(HomeFeedPane, {
            showHomeMotto: false,
            topics: [],
            categories: [],
            currentSort: "latest",
            topPeriod: "weekly",
            selectedCategoryId: null,
            selectedTag: null,
            selectedTopicId: null,
            isAuthorized: true,
            currentUser: null,
            unreadNotificationCount: 0,
            pendingNewCount: 0,
            isLoading: false,
            isLoadingMore: false,
            hasMore: false,
            errorMessage: "请完成站点验证后重试",
            errorIsChallenge429: false,
            retryAt: undefined,
            loadMoreError: null,
            loadMoreErrorIsChallenge429: false,
            loadMoreRetryAt: undefined,
            cfAttentionNeeded: true,
            isCompact: false,
            defaultSearchExpanded: false,
            readFloors: {},
            onSelectSort: vi.fn(),
            onSelectTopPeriod: vi.fn(),
            onSelectCategory: vi.fn(),
            onSelectTag: vi.fn(),
            onSelectTopic: vi.fn(),
            onRefresh,
            onApplyPendingNew: vi.fn(),
            onLoadMore: vi.fn(),
            onToggleCompact: vi.fn(),
            onOpenSearch: vi.fn(),
            onOpenNotifications: vi.fn(),
            onOpenAuth: vi.fn(),
            onTriggerVerify,
          })
        );
      });

      const buttons = [...node.querySelectorAll("button")];
      const verifyBtn = buttons.find((b) => b.textContent?.trim() === "去验证");
      const retryBtn = buttons.find((b) => b.textContent?.trim() === "重试");
      expect(verifyBtn).toBeDefined();
      expect(retryBtn).toBeDefined();

      act(() => {
        retryBtn!.click();
      });
      expect(onRefresh).toHaveBeenCalledTimes(1);
      expect(onTriggerVerify).not.toHaveBeenCalled();
    } finally {
      act(() => root.unmount());
      node.remove();
    }
  });

  it("renders a 刷新 button beside 去验证 on TopicReaderPane inline bar and error state", () => {
    const onTriggerVerify = vi.fn();
    const onRefresh = vi.fn();
    const node = document.createElement("div");
    document.body.appendChild(node);
    const root = createRoot(node);

    try {
      act(() => {
        root.render(
          React.createElement(TopicReaderPane, {
            summary: {
              id: 123,
              title: "测试话题",
              slug: "test",
              postsCount: 1,
              replyCount: 0,
              views: 1,
              likeCount: 0,
              highestPostNumber: 1,
              unreadPosts: 0,
              unseen: false,
              pinned: false,
              closed: false,
              archived: false,
              bookmarked: false,
              tags: [],
              createdAt: "2026-12-10T00:00:00Z",
              lastPostedAt: "2026-12-10T00:00:00Z",
              originalPoster: { userId: 1, username: "alice", avatarTemplate: "" },
            },
            detail: null,
            targetPostNumber: null,
            targetJumpNonce: 0,
            isLoading: false,
            isLoadingMore: false,
            errorMessage: "请完成站点验证后重试",
            errorIsChallenge429: false,
            retryAt: null,
            cfAttentionNeeded: true,
            isAuthorized: true,
            currentUser: null,
            onlyOpFilter: false,
            summaryFilter: false,
            isNarrow: false,
            onBack: vi.fn(),
            onRefresh,
            onLoadMore: vi.fn(),
            onToggleOnlyOp: vi.fn(),
            onToggleSummary: vi.fn(),
            onReplyTopic: vi.fn(),
            onReplyPost: vi.fn(),
            onEditPost: vi.fn(),
            onDeletePost: vi.fn(),
            onOpenUser: vi.fn(),
            onOpenTopicById: vi.fn(),
            onRequestGuestLogin: vi.fn(),
            onTriggerVerify,
            onDismissCfAttention: vi.fn(),
          } as any)
        );
      });

      const buttons = [...node.querySelectorAll("button")];
      const topRefreshBtn = buttons.find((b) => b.getAttribute("aria-label") === "直接刷新重试");
      const emptyRetryBtn = buttons.find((b) => b.textContent?.trim() === "重试");
      expect(topRefreshBtn).toBeDefined();
      expect(emptyRetryBtn).toBeDefined();

      act(() => {
        topRefreshBtn!.click();
        emptyRetryBtn!.click();
      });
      expect(onRefresh).toHaveBeenCalledTimes(2);
      expect(onTriggerVerify).not.toHaveBeenCalled();
    } finally {
      act(() => root.unmount());
      node.remove();
    }
  });

  it("visible-login-session.js waits briefly while #d-splash is visibly spinning before probing guest state", () => {
    const probePath = path.resolve(__dirname, "../../../composeApp/src/androidMain/assets/visible-login-session.js");
    const forumPath = path.resolve(__dirname, "../../../composeApp/src/androidMain/assets/visible-forum-page.js");
    const probeSrc = fs.readFileSync(probePath, "utf8");
    const forumSrc = fs.readFileSync(forumPath, "utf8");

    expect(probeSrc).toContain("document.getElementById('d-splash')");
    expect(probeSrc).toContain("probe.splashSince");

    // Syntax check both assets via Function constructor
    expect(() => new Function(`return (${probeSrc.trim()})`)).not.toThrow();
    expect(() => new Function(`return (${forumSrc.trim()})`)).not.toThrow();
  });
});
