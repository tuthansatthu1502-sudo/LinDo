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
import { fetchPostReplies } from "../lib/api";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;
if (typeof Element !== "undefined" && !Element.prototype.scrollIntoView) {
  Element.prototype.scrollIntoView = vi.fn();
}

const mountedRoots: Array<{ root: Root; el: HTMLDivElement }> = [];

function makePost(id: number, postNumber: number, extra: Partial<PostItemModel> = {}): PostItemModel {
  return {
    id,
    topicId: 9045,
    postNumber,
    username: extra.username ?? `user_${postNumber}`,
    displayName: extra.displayName ?? `User ${postNumber}`,
    trustLevel: 2,
    isModerator: false,
    isAdmin: false,
    avatarTemplate: "",
    createdAt: "2026-12-18T10:00:00Z",
    cookedHtml: extra.cookedHtml ?? `<p>Body for floor ${postNumber}</p>`,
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
    ...extra,
  };
}

function baseProps(detail: TopicDetailModel, overrides: Partial<React.ComponentProps<typeof TopicReaderPane>> = {}) {
  const summary: TopicSummary = {
    id: 9045,
    title: "Issue 45 Nested Reply Dedup",
    slug: "issue-45-dedup",
    postsCount: detail.postsCount,
    highestPostNumber: detail.highestPostNumber ?? detail.posts.length,
    replyCount: Math.max(0, detail.postsCount - 1),
    views: 80,
    likeCount: 1,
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
    lastPostedAt: "2026-12-18T12:00:00Z",
    createdAt: "2026-12-18T10:00:00Z",
    originalPoster: { userId: 1, username: "user_1", name: "User 1", avatarTemplate: "" },
  };
  return {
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
    ...overrides,
  } as React.ComponentProps<typeof TopicReaderPane>;
}

function makeDetail(posts: PostItemModel[]): TopicDetailModel {
  return {
    id: 9045,
    title: "Issue 45 Nested Reply Dedup",
    categoryId: 4,
    categoryName: "开发调优",
    categoryColorHex: "2563EB",
    tags: [],
    views: 80,
    likeCount: 1,
    postsCount: posts.length,
    highestPostNumber: posts[posts.length - 1]?.postNumber ?? 1,
    closed: false,
    archived: false,
    bookmarked: false,
    notificationLevel: 1,
    streamIds: posts.map((p) => p.id),
    posts,
    opUsername: "user_1",
    hasSummary: false,
  };
}

describe("GitHub #45 nested inline reply deduplication", () => {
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

  it("hides a leaf reply from top-level stream while its parent inline replies are expanded, and restores it when collapsed", () => {
    const posts = [
      makePost(4501, 1, { replyCount: 0 }),
      makePost(4502, 2, { replyCount: 1 }),
      makePost(4503, 3, {
        replyToPostNumber: 2,
        replyCount: 0,
        cookedHtml: "<p>楼中楼唯一展示内容</p>",
      }),
      makePost(4504, 4, { replyCount: 0 }),
    ];
    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(React.createElement(TopicReaderPane, baseProps(makeDetail(posts))));
    });

    // Collapsed: top-level #3 shown once, inline #3 absent.
    expect(el.querySelector('[data-floor="3"]')).not.toBeNull();
    expect(el.querySelector('[data-inline-reply-id="4503"]')).toBeNull();

    const toggle2 = () =>
      Array.from(el.querySelectorAll<HTMLButtonElement>('article[data-floor="2"] button[aria-expanded]')).find(
        (b) => b.textContent?.includes("1 条回复")
      )!;

    // Expand #2 -> #3 shown inline ONLY, NOT duplicated at top level, and NO false middle-gap banner.
    act(() => {
      toggle2().click();
    });
    expect(el.querySelector('[data-inline-reply-id="4503"]')).not.toBeNull();
    expect(el.querySelector('[data-floor="3"]')).toBeNull();
    expect(el.textContent).not.toContain("中间楼层");

    // Collapse #2 -> #3 reappears in top-level stream.
    act(() => {
      toggle2().click();
    });
    expect(el.querySelector('[data-inline-reply-id="4503"]')).toBeNull();
    expect(el.querySelector('[data-floor="3"]')).not.toBeNull();
  });

  it("keeps reply visible in top-level stream in flatPostStreamLayout or when it has its own child replies", () => {
    const postsWithGrandchild = [
      makePost(4511, 1),
      makePost(4512, 2, { replyCount: 1 }),
      makePost(4513, 3, { replyToPostNumber: 2, replyCount: 1 }),
      makePost(4514, 4, { replyToPostNumber: 3, replyCount: 0 }),
    ];
    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(
        React.createElement(
          TopicReaderPane,
          baseProps(makeDetail(postsWithGrandchild), { expandFloorRepliesByDefault: true })
        )
      );
    });
    // #3 has child #4 -> MUST remain visible at top level so #4 is never orphaned.
    expect(el.querySelector('[data-floor="3"]')).not.toBeNull();

    // flatPostStreamLayout -> leaf reply #3 stays visible at top level.
    const leafPosts = [
      makePost(4521, 1),
      makePost(4522, 2, { replyCount: 1 }),
      makePost(4523, 3, { replyToPostNumber: 2, replyCount: 0 }),
    ];
    act(() => {
      root.render(
        React.createElement(
          TopicReaderPane,
          baseProps(makeDetail(leafPosts), { flatPostStreamLayout: true, expandFloorRepliesByDefault: true })
        )
      );
    });
    expect(el.querySelector('[data-floor="3"]')).not.toBeNull();
  });

  it("keeps an inlined leaf reply visible at top-level when it is the explicit targetFloor jump target", () => {
    const posts = [
      makePost(4531, 1),
      makePost(4532, 2, { replyCount: 1 }),
      makePost(4533, 3, { replyToPostNumber: 2, replyCount: 0 }),
    ];
    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(
        React.createElement(
          TopicReaderPane,
          baseProps(makeDetail(posts), { expandFloorRepliesByDefault: true, targetFloor: 3 })
        )
      );
    });
    expect(el.querySelector('[data-floor="3"]')).not.toBeNull();
  });

  it("exposes copy and more (edit/delete) actions on inlined leaf replies in non-flat mode and removes deleted reply", async () => {
    const deleteCalls: Array<{ url: string; method: string }> = [];
    invokeMock.mockImplementation(async (cmd: string, args?: any) => {
      if (cmd === "site_request") {
        const url = String(args?.url ?? "");
        const method = String(args?.method ?? "GET");
        if (url.includes("/posts/4542/replies.json")) {
          // Simulate Discourse /replies.json omitting can_delete while setting yours: true
          return {
            status: 200,
            body: JSON.stringify([
              {
                id: 4543,
                topic_id: 9045,
                post_number: 3,
                username: "me",
                name: "Me",
                cooked: "<p>我的嵌套回复</p>",
                created_at: "2026-12-21T10:00:00Z",
                reply_to_post_number: 2,
                yours: true,
              },
              {
                id: 4544,
                topic_id: 9045,
                post_number: 4,
                username: "me",
                name: "Me",
                cooked: "<p>服务端明确禁止删除</p>",
                created_at: "2026-12-21T10:01:00Z",
                reply_to_post_number: 2,
                yours: true,
                can_delete: false,
              },
            ]),
            isChallenge: false,
            isUnauthenticated: false,
          };
        }
        if (method === "DELETE" && url.includes("/posts/4543.json")) {
          deleteCalls.push({ url, method });
          return { status: 200, body: "{}", isChallenge: false, isUnauthenticated: false };
        }
        return { status: 200, body: "{}", isChallenge: false, isUnauthenticated: false };
      }
      return {};
    });

    // Verify parsePostModel via fetchPostReplies: omitted can_delete falls back to yours for postNumber > 1,
    // while explicit can_delete: false stays false.
    const parsedReplies = await fetchPostReplies(4542, 9045);
    expect(parsedReplies.find((r) => r.id === 4543)?.canDelete).toBe(true);
    expect(parsedReplies.find((r) => r.id === 4543)?.canEdit).toBe(true);
    expect(parsedReplies.find((r) => r.id === 4544)?.canDelete).toBe(false);

    const posts = [
      makePost(4541, 1),
      makePost(4542, 2, { replyCount: 1 }),
      makePost(4543, 3, {
        username: "me",
        displayName: "Me",
        replyToPostNumber: 2,
        replyCount: 0,
        canEdit: true,
        canDelete: true,
        yours: true,
        cookedHtml: "<p>我的嵌套回复</p>",
      }),
    ];
    const onRemovePost = vi.fn();
    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(
        React.createElement(
          TopicReaderPane,
          baseProps(makeDetail(posts), {
            flatPostStreamLayout: false,
            expandFloorRepliesByDefault: true,
            onRemovePost,
          })
        )
      );
    });

    // In non-flat mode, #3 is deduplicated out of top-level floors and rendered ONLY inside #2's inline thread
    expect(el.querySelector('[data-floor="3"]')).toBeNull();
    const inlineCard = el.querySelector<HTMLElement>('[data-inline-reply-id="4543"]')!;
    expect(inlineCard).not.toBeNull();
    expect(inlineCard.querySelector('[data-inline-reply-copy-btn="3"]')).not.toBeNull();

    const moreBtn = inlineCard.querySelector<HTMLButtonElement>('[data-inline-reply-more-btn="3"]')!;
    expect(moreBtn).not.toBeNull();
    act(() => {
      moreBtn.click();
    });

    const moreMenu = document.body.querySelector<HTMLElement>('[data-floor-more-menu="4543"]')!;
    expect(moreMenu).not.toBeNull();
    expect(moreMenu.textContent).toContain("编辑回复");
    expect(moreMenu.textContent).toContain("删除回复");

    const deleteMenuBtn = Array.from(moreMenu.querySelectorAll<HTMLButtonElement>("button")).find(
      (b) => b.textContent?.includes("删除回复")
    )!;
    act(() => {
      deleteMenuBtn.click();
    });

    // Confirm deletion in ConfirmDialog portal
    const confirmDeleteBtn = Array.from(document.body.querySelectorAll<HTMLButtonElement>("button")).find(
      (b) => b.textContent?.trim() === "删除"
    )!;
    expect(confirmDeleteBtn).toBeTruthy();
    await act(async () => {
      confirmDeleteBtn.click();
      await Promise.resolve();
      await Promise.resolve();
    });

    expect(deleteCalls).toHaveLength(1);
    expect(onRemovePost).toHaveBeenCalledWith(4543, 2);
  });
});
