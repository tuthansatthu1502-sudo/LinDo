/**
 * @vitest-environment jsdom
 */
import fs from "node:fs";
import path from "node:path";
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

const APP_CSS_PATH = path.resolve(__dirname, "../styles/app.css");
const mountedRoots: Array<{ root: Root; el: HTMLDivElement }> = [];

function makePost(id: number, postNumber: number, extra: Partial<PostItemModel> = {}): PostItemModel {
  return {
    id,
    topicId: extra.topicId ?? 9050,
    postNumber,
    username: extra.username ?? `user_${postNumber}`,
    displayName: extra.displayName ?? `User ${postNumber}`,
    trustLevel: 2,
    isModerator: false,
    isAdmin: false,
    avatarTemplate: "",
    createdAt: "2026-12-19T09:00:00Z",
    cookedHtml: extra.cookedHtml ?? `<p>Floor #${postNumber} body text</p>`,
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

function makeSummary(): TopicSummary {
  return {
    id: 9050,
    title: "Issue 50 Scroll Containment Test",
    slug: "issue-50-test",
    postsCount: 12,
    highestPostNumber: 12,
    replyCount: 11,
    views: 100,
    likeCount: 5,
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
    lastPostedAt: "2026-12-19T10:00:00Z",
    createdAt: "2026-12-19T09:00:00Z",
    originalPoster: { userId: 1, username: "user_1", name: "User 1", avatarTemplate: "" },
  };
}

function makeDetail(posts: PostItemModel[]): TopicDetailModel {
  return {
    id: 9050,
    title: "Issue 50 Scroll Containment Test",
    categoryId: 4,
    categoryName: "开发调优",
    categoryColorHex: "2563EB",
    tags: [],
    views: 100,
    likeCount: 5,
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

function baseProps(detail: TopicDetailModel) {
  return {
    summary: makeSummary(),
    detail,
    isLoading: false,
    errorMessage: null,
    isAuthorized: true,
    currentUser: { userId: 999, username: "reader_me", name: "Reader Me", avatarTemplate: "", trustLevel: 2 },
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
  } as unknown as React.ComponentProps<typeof TopicReaderPane>;
}

describe("GitHub #50 Windows scroll containment & portaled floor popovers", () => {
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
    vi.restoreAllMocks();
  });

  it("keeps lindo-offscreen-floor permanently on every article floor, including floors #1-#3 near the viewport", () => {
    const posts = Array.from({ length: 12 }, (_, idx) =>
      makePost(5001 + idx, idx + 1, { acceptedAnswer: idx === 1 })
    );
    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(React.createElement(TopicReaderPane, baseProps(makeDetail(posts))));
    });

    const articles = Array.from(el.querySelectorAll("article[data-floor]"));
    expect(articles.length).toBe(12);
    for (const article of articles) {
      expect(
        article.classList.contains("lindo-offscreen-floor"),
        `floor ${article.getAttribute("data-floor")} must permanently keep lindo-offscreen-floor`
      ).toBe(true);
    }
  });

  it("portals reaction picker and floor more menu to document.body so contain:paint never clips short floors", () => {
    const posts = Array.from({ length: 5 }, (_, idx) => makePost(5101 + idx, idx + 1));
    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(React.createElement(TopicReaderPane, baseProps(makeDetail(posts))));
    });

    const article2 = el.querySelector<HTMLElement>('article[data-floor="2"]')!;
    const reactionBtn = article2.querySelector<HTMLButtonElement>('button[title="选择表情回应"]')!;
    vi.spyOn(reactionBtn, "getBoundingClientRect").mockReturnValue({
      top: 160,
      bottom: 188,
      left: 500,
      right: 528,
      width: 28,
      height: 28,
      x: 500,
      y: 160,
      toJSON: () => ({}),
    });

    act(() => {
      reactionBtn.click();
    });

    const reactionPopover = document.body.querySelector<HTMLElement>('[data-floor-reaction-popover="5102"]');
    expect(reactionPopover).not.toBeNull();
    expect(article2.contains(reactionPopover)).toBe(false);
    expect(reactionPopover!.style.position).toBe("fixed");

    const moreBtn = article2.querySelector<HTMLButtonElement>('button[title="更多楼层操作"]')!;
    vi.spyOn(moreBtn, "getBoundingClientRect").mockReturnValue({
      top: 260,
      bottom: 288,
      left: 540,
      right: 568,
      width: 28,
      height: 28,
      x: 540,
      y: 260,
      toJSON: () => ({}),
    });

    act(() => {
      moreBtn.click();
    });

    const moreMenu = document.body.querySelector<HTMLElement>('[data-floor-more-menu="5102"]');
    expect(moreMenu).not.toBeNull();
    expect(article2.contains(moreMenu)).toBe(false);
    expect(moreMenu!.style.position).toBe("fixed");
  });

  it("keeps .lindo-accepted-floor::before inside the article paint box (no negative left offset)", () => {
    const css = fs.readFileSync(APP_CSS_PATH, "utf8");
    const match = css.match(/\.lindo-accepted-floor::before\s*\{[^}]*\}/);
    expect(match).not.toBeNull();
    expect(match![0]).not.toMatch(/left\s*:\s*-\d+/);
    expect(match![0]).toMatch(/left\s*:\s*0\b/);
  });
});
