/**
 * @vitest-environment jsdom
 */
import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PostItemModel, TopicDetailModel, TopicSummary } from "../lib/types";

const invokeMock = vi.hoisted(() => vi.fn());
vi.mock("@tauri-apps/api/core", () => ({ invoke: invokeMock }));
vi.mock("@tauri-apps/api/event", () => ({
  listen: vi.fn(async () => () => {}),
  emit: vi.fn(async () => {}),
}));
vi.mock("@tauri-apps/api/window", () => ({
  getCurrentWindow: () => ({
    startDragging: vi.fn(),
    isMaximized: vi.fn(async () => false),
    minimize: vi.fn(),
    toggleMaximize: vi.fn(),
    close: vi.fn(),
    onResized: vi.fn(async () => () => {}),
  }),
}));
vi.mock("@tauri-apps/plugin-opener", () => ({ openUrl: vi.fn() }));
vi.mock("../lib/forumMedia", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/forumMedia")>();
  return {
    ...actual,
    observeCookedForumImages: () => () => {},
    useForumImageSrc: (url?: string | null) => url ?? "",
    resolveForumMediaUrl: async (url: string) => url,
  };
});
vi.mock("../lib/richDecorators", () => ({
  observeCookedRichContent: () => () => {},
}));

import { TopicReaderPane } from "../components/TopicReaderPane";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;
if (typeof Element !== "undefined" && !Element.prototype.scrollIntoView) {
  Element.prototype.scrollIntoView = vi.fn();
}

const mountedRoots: Array<{ root: Root; el: HTMLDivElement }> = [];

function makePost(): PostItemModel {
  return {
    id: 3701,
    topicId: 9037,
    postNumber: 1,
    username: "user_1",
    displayName: "User 1",
    trustLevel: 2,
    isModerator: false,
    isAdmin: false,
    avatarTemplate: "",
    createdAt: "2026-12-17T09:00:00Z",
    cookedHtml: '<p><img class="lindo-excerpt-img" src="https://example.com/broken-404.png" alt="示意图"></p>',
    likeCount: 0,
    liked: false,
    canEdit: false,
    canDelete: false,
    bookmarked: false,
    acceptedAnswer: false,
    canAcceptAnswer: false,
    replyCount: 0,
    reactions: [],
    boosts: [],
    isDeletedTombstone: false,
    isSmallAction: false,
    polls: [],
  };
}

describe("GitHub #37 broken image inline SVG fallback (prevents GTK image-missing crash)", () => {
  beforeEach(() => {
    invokeMock.mockReset();
    invokeMock.mockResolvedValue({});
  });

  afterEach(() => {
    while (mountedRoots.length) {
      const item = mountedRoots.pop()!;
      act(() => item.root.unmount());
      item.el.remove();
    }
  });

  it("replaces failed post images with an inline data:image/svg+xml placeholder and marks data-broken-fallback=1", () => {
    const post = makePost();
    const summary: TopicSummary = {
      id: 9037,
      title: "Issue 37 Broken Image Test",
      slug: "issue-37-img",
      postsCount: 1,
      highestPostNumber: 1,
      replyCount: 0,
      views: 10,
      likeCount: 0,
      categoryId: 4,
      categoryName: "开发调优",
      categoryColorHex: "2563EB",
      tags: [],
      pinned: false,
      closed: false,
      archived: false,
      unreadPosts: 0,
      unseen: false,
      bookmarked: false,
      lastReadPostNumber: 1,
      lastPostedAt: "2026-12-17T09:00:00Z",
      createdAt: "2026-12-17T09:00:00Z",
      originalPoster: { userId: 1, username: "user_1", name: "User 1", avatarTemplate: "" },
    };
    const detail: TopicDetailModel = {
      id: 9037,
      title: summary.title,
      categoryId: 4,
      categoryName: "开发调优",
      categoryColorHex: "2563EB",
      tags: [],
      views: 10,
      likeCount: 0,
      postsCount: 1,
      highestPostNumber: 1,
      closed: false,
      archived: false,
      bookmarked: false,
      notificationLevel: 1,
      streamIds: [post.id],
      posts: [post],
      opUsername: "user_1",
      hasSummary: false,
    };

    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(
        React.createElement(TopicReaderPane, {
          summary,
          detail,
          isLoading: false,
          errorMessage: null,
          isAuthorized: true,
          currentUser: { userId: 99, username: "me", name: "Me", avatarTemplate: "", trustLevel: 2 },
          onlyOpFilter: false,
          summaryFilter: false,
          onToggleOnlyOp: vi.fn(),
          onToggleSummaryFilter: vi.fn(),
          onRefresh: vi.fn(),
          onBack: vi.fn(),
          showBackButton: false,
          onOpenComposer: vi.fn(),
          onRequestGuestLogin: vi.fn(),
          onInspectUser: vi.fn(),
          onAppendPosts: vi.fn(),
          onUpdateDetail: vi.fn(),
          onReplaceStreamWindow: vi.fn(),
          onSaveScrollState: vi.fn(),
          onSelectTopicUrl: vi.fn(),
        } as unknown as React.ComponentProps<typeof TopicReaderPane>)
      );
    });

    const img = el.querySelector<HTMLImageElement>(".lindo-cooked img")!;
    expect(img).not.toBeNull();
    act(() => {
      img.dispatchEvent(new Event("error", { bubbles: false }));
    });
    expect(img.getAttribute("data-broken-fallback")).toBe("1");
    expect(img.getAttribute("src") || "").toMatch(/^data:image\/svg\+xml/i);
  });
});
