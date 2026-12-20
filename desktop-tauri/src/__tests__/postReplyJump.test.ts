// @vitest-environment jsdom
import fs from "node:fs";
import path from "node:path";
import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PostItemModel, TopicDetailModel, TopicSummary } from "../lib/types";

const invokeMock = vi.fn();

vi.mock("@tauri-apps/api/core", () => ({
  invoke: (...args: any[]) => invokeMock(...args),
}));

vi.mock("@tauri-apps/api/window", () => ({
  getCurrentWindow: () => ({
    startDragging: vi.fn(),
    toggleMaximize: vi.fn(),
  }),
}));

vi.mock("@tauri-apps/plugin-opener", () => ({
  openUrl: vi.fn(),
}));

import { TopicReaderPane, middleGapsByNextPost } from "../components/TopicReaderPane";
import {
  getUnloadedAfterTailIds,
  mergePublishedTailPosts,
  planPostReplyUpdate,
  resolveContiguousJumpWindowPosts,
  resolveFallbackReplyTailFloor,
  shouldAnchorMiddleGapFromBelow,
  type InlineReplyJumpTarget,
} from "../lib/postReplyJump";

(globalThis as any).IS_REACT_ACT_ENVIRONMENT = true;

let activeRoot: Root | null = null;
let activeContainer: HTMLDivElement | null = null;

function unmountActive(): void {
  if (activeRoot) {
    act(() => {
      activeRoot!.unmount();
    });
    activeRoot = null;
  }
  if (activeContainer) {
    activeContainer.remove();
    activeContainer = null;
  }
}

function makePost(
  id: number,
  postNumber: number,
  overrides: Partial<PostItemModel> = {}
): PostItemModel {
  return {
    id,
    topicId: 9001,
    postNumber,
    username: postNumber === 1 ? "op_user" : `user_${postNumber}`,
    displayName: postNumber === 1 ? "OP User" : `User ${postNumber}`,
    avatarTemplate: "",
    trustLevel: 2,
    isModerator: false,
    isAdmin: false,
    cookedHtml: `<p>Floor #${postNumber} body</p>`,
    createdAt: "2026-12-11T00:00:00Z",
    likeCount: 0,
    liked: false,
    bookmarked: false,
    canEdit: false,
    canDelete: false,
    acceptedAnswer: false,
    canAcceptAnswer: false,
    replyCount: 0,
    reactions: [],
    boosts: [],
    polls: [],
    ...overrides,
  };
}

function makePaginatedDetail(totalCount: number, loadedCount: number): TopicDetailModel {
  const streamIds = Array.from({ length: totalCount }, (_, i) => 1000 + i + 1);
  const posts = Array.from({ length: loadedCount }, (_, i) =>
    makePost(1000 + i + 1, i + 1)
  );
  return {
    id: 9001,
    title: "Long Paginated Topic",
    postsCount: totalCount,
    views: 500,
    likeCount: 12,
    highestPostNumber: totalCount,
    streamIds,
    opUsername: "op_user",
    closed: false,
    archived: false,
    bookmarked: false,
    notificationLevel: 1,
    hasSummary: false,
    tags: [],
    posts,
  };
}

const SAMPLE_SUMMARY: TopicSummary = {
  id: 9001,
  title: "Long Paginated Topic",
  slug: "long-paginated-topic",
  postsCount: 80,
  replyCount: 79,
  views: 500,
  likeCount: 12,
  highestPostNumber: 80,
  unreadPosts: 0,
  unseen: false,
  pinned: false,
  closed: false,
  archived: false,
  bookmarked: false,
  tags: [],
  createdAt: "2026-12-11T00:00:00Z",
  lastPostedAt: "2026-12-11T01:00:00Z",
  originalPoster: {
    userId: 1,
    username: "op_user",
    name: "OP User",
    avatarTemplate: "",
  },
};

const identityMerge = (_existing: PostItemModel | undefined, incoming: PostItemModel) => incoming;

describe("Post-reply jump & middle-gap anchor fixes (#147)", () => {
  beforeEach(() => {
    vi.useRealTimers();
    invokeMock.mockReset();
    invokeMock.mockResolvedValue({ status: 200, body: "{}" });
    (globalThis as any).IntersectionObserver = class {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
  });

  afterEach(() => {
    unmountActive();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it("replying to floor #K (K>=2) in a paginated long topic plans inline target without creating a #20->#81 gap", () => {
    const detail = makePaginatedDetail(80, 20);
    expect(getUnloadedAfterTailIds(detail)).toHaveLength(60);

    const newReply = makePost(1081, 81, {
      username: "me",
      displayName: "Me",
      replyToPostNumber: 5,
      cookedHtml: "<p>Reply directly to floor 5</p>",
    });

    const plan = planPostReplyUpdate(detail, newReply, identityMerge);
    expect(plan.mode).toBe("inline");
    if (plan.mode !== "inline") throw new Error("expected inline plan");

    expect(plan.parentPostId).toBe(1005);
    expect(plan.parentFloor).toBe(5);
    // Posts remain contiguous #1..#20 (ZERO artificial 60-post middle gap!)
    expect(plan.nextDetail.posts).toHaveLength(20);
    expect(plan.nextDetail.posts.some((p) => p.id === 1081)).toBe(false);
    expect(middleGapsByNextPost(plan.nextDetail.streamIds, plan.nextDetail.posts, new Set()).size).toBe(0);
    // Parent floor #5 replyCount bumped, streamIds & highestPostNumber updated
    expect(plan.nextDetail.posts.find((p) => p.id === 1005)?.replyCount).toBe(1);
    expect(plan.nextDetail.streamIds[plan.nextDetail.streamIds.length - 1]).toBe(1081);
    expect(plan.nextDetail.highestPostNumber).toBe(81);
    expect(plan.nextDetail.postsCount).toBe(81);
  });

  it("replying to floor #K on a short topic (already at true tail) targets inline under #K AND appends #N to posts", () => {
    const detail = makePaginatedDetail(6, 6);
    const newReply = makePost(1007, 7, { replyToPostNumber: 3 });

    const plan = planPostReplyUpdate(detail, newReply, identityMerge);
    expect(plan.mode).toBe("inline");
    if (plan.mode !== "inline") throw new Error("expected inline plan");
    expect(plan.parentFloor).toBe(3);
    expect(plan.nextDetail.posts).toHaveLength(7);
    expect(plan.nextDetail.posts[6].postNumber).toBe(7);
    expect(plan.nextDetail.posts.find((p) => p.postNumber === 3)?.replyCount).toBe(1);
  });

  it("replying to topic / OP #1 in a paginated long topic plans tail_fetch (last 20 IDs) and merges cleanly without gap above #81", () => {
    const detail = makePaginatedDetail(80, 20);
    const newReply = makePost(1081, 81, { replyToPostNumber: undefined });

    const plan = planPostReplyUpdate(detail, newReply, identityMerge);
    expect(plan.mode).toBe("tail_fetch");
    if (plan.mode !== "tail_fetch") throw new Error("expected tail_fetch plan");

    expect(plan.targetFloor).toBe(81);
    expect(plan.tailFetchIds).toHaveLength(20);
    expect(plan.tailFetchIds[0]).toBe(1062);
    expect(plan.tailFetchIds[19]).toBe(1081);

    const fetchedTail = Array.from({ length: 19 }, (_, i) => makePost(1062 + i, 62 + i));
    const merged = mergePublishedTailPosts(detail, fetchedTail, newReply, identityMerge);
    expect(merged.posts.map((p) => p.postNumber)).toEqual([
      ...Array.from({ length: 20 }, (_, i) => i + 1),
      ...Array.from({ length: 20 }, (_, i) => 62 + i),
    ]);
    // Gap is now way up before #62, NOT directly above #81
    const gaps = middleGapsByNextPost(merged.streamIds, merged.posts, new Set());
    expect(gaps.has(1081)).toBe(false);
    expect(gaps.get(1062)).toHaveLength(41);
  });

  it("shouldAnchorMiddleGapFromBelow anchors from below ONLY when active floor is below the gap or marker hits sticky header (never during downward scroll from #1..#20)", () => {
    // Active floor is at or below the gap (e.g. landed on #81 with gap #21..#80 above it) -> anchor from below!
    expect(
      shouldAnchorMiddleGapFromBelow({
        markerTop: 360,
        rootTop: 0,
        headerHeight: 56,
        lowerFloorNumber: 81,
        activeAnchorFloor: 81,
      })
    ).toBe(true);

    // Scrolling UP toward the gap so marker enters the top sticky-header zone -> anchor from below!
    expect(
      shouldAnchorMiddleGapFromBelow({
        markerTop: 64,
        rootTop: 0,
        headerHeight: 56,
        lowerFloorNumber: 81,
        activeAnchorFloor: 20,
      })
    ).toBe(true);

    // Scrolling DOWN through #1..#20 (even if the gap marker enters mid-viewport) -> MUST return false so #21..#40 loads downward without yanking to #81!
    expect(
      shouldAnchorMiddleGapFromBelow({
        markerTop: 360,
        rootTop: 0,
        headerHeight: 56,
        lowerFloorNumber: 81,
        activeAnchorFloor: 20,
      })
    ).toBe(false);

    // Genuine scrolling down into a gap near bottom edge -> load from top!
    expect(
      shouldAnchorMiddleGapFromBelow({
        markerTop: 780,
        rootTop: 0,
        headerHeight: 56,
        lowerFloorNumber: 81,
        activeAnchorFloor: 19,
      })
    ).toBe(false);
  });

  it("resolveFallbackReplyTailFloor jumps to tail (>1) instead of scrollTop=0 when publishReply returns post=null", () => {
    const detail = makePaginatedDetail(80, 20);
    expect(resolveFallbackReplyTailFloor(detail, SAMPLE_SUMMARY)).toBe(81);
    expect(resolveFallbackReplyTailFloor(null, SAMPLE_SUMMARY)).toBe(81);
    expect(resolveFallbackReplyTailFloor(null, null)).toBe(2);
  });

  it("TopicReaderPane auto-expands floor #5, renders #81 inline with data-inline-reply-id & highlight flash, and scrolls to it", () => {
    const detail = makePaginatedDetail(80, 20);
    const newReply = makePost(1081, 81, {
      username: "me",
      displayName: "Me",
      replyToPostNumber: 5,
      cookedHtml: "<p>My inline reply under floor 5</p>",
    });
    const plan = planPostReplyUpdate(detail, newReply, identityMerge);
    if (plan.mode !== "inline") throw new Error("expected inline plan");

    const scrollIntoViewSpy = vi.fn();
    const origScrollIntoView = Element.prototype.scrollIntoView;
    Element.prototype.scrollIntoView = scrollIntoViewSpy;

    try {
      activeContainer = document.createElement("div");
      document.body.appendChild(activeContainer);
      activeRoot = createRoot(activeContainer);

      const inlineTarget: InlineReplyJumpTarget = {
        topicId: 9001,
        parentPostId: 1005,
        parentFloor: 5,
        replyPost: newReply,
        nonce: 1,
      };

      act(() => {
        activeRoot!.render(
          React.createElement(TopicReaderPane, {
            summary: SAMPLE_SUMMARY,
            detail: plan.nextDetail,
            isLoading: false,
            errorMessage: null,
            targetFloor: null,
            highlightTargetFloor: false,
            focusTargetFooter: false,
            targetJumpNonce: 0,
            targetInlineReply: inlineTarget,
            onlyOpFilter: false,
            isAuthorized: true,
            currentUser: {
              userId: 99,
              username: "me",
              displayName: "Me",
              avatarTemplate: "",
              trustLevel: 2,
            },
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
      });

      const inlineEl = activeContainer.querySelector<HTMLElement>(
        '[data-inline-reply-id="1081"]'
      );
      expect(inlineEl).not.toBeNull();
      expect(inlineEl!.getAttribute("data-inline-reply-floor")).toBe("81");
      expect(inlineEl!.className).toContain("lindo-inline-reply-flash");
      expect(inlineEl!.textContent).toContain("My inline reply under floor 5");
      // Inline reply is nested inside floor #5, and NO standalone #81 floor or middle gap was injected!
      expect(inlineEl!.closest('[data-floor="5"]')).not.toBeNull();
      expect(activeContainer.querySelector('[data-floor="81"]')).toBeNull();
      expect(scrollIntoViewSpy).toHaveBeenCalled();
    } finally {
      Element.prototype.scrollIntoView = origScrollIntoView;
    }
  });

  it("App.tsx onPublished resets targetFloorFocusFooter, highlights bottom floor, handles filtered replies, and avoids scrollTop=0 fallback", () => {
    const appSrc = fs.readFileSync(path.resolve(__dirname, "../App.tsx"), "utf8");
    expect(appSrc).toContain("planPostReplyUpdate(curDetail, post, mergePostPreservingBadges)");
    expect(appSrc).toContain("setTargetFloorFocusFooter(false)");
    expect(appSrc).toContain("setTargetFloorHighlight(true)");
    expect(appSrc).toContain("resolveFallbackReplyTailFloor(activeDetailRef.current, activeSummary)");
    expect(appSrc).toContain("mergePublishedTailPosts(prev, fetchedTail, post, mergePostPreservingBadges)");
  });

  it.each([
    { label: "opened from top (targetFloor=null)", targetFloor: null as number | null, resumeScrollTop: undefined as number | undefined },
    { label: "opened at initial floor #2", targetFloor: 2, resumeScrollTop: undefined as number | undefined },
    { label: "resumed from saved tab scrollTop=120", targetFloor: 2, resumeScrollTop: 120 },
  ])("does not yank scrollTop back when a live reply increments lastFloor ($label)", ({ targetFloor, resumeScrollTop }) => {
    const baseDetail = makePaginatedDetail(15, 15);
    const baseSummary: TopicSummary = {
      ...SAMPLE_SUMMARY,
      postsCount: 15,
      replyCount: 14,
      highestPostNumber: 15,
    };

    const scrollIntoViewSpy = vi.fn();
    const origScrollIntoView = Element.prototype.scrollIntoView;
    Element.prototype.scrollIntoView = scrollIntoViewSpy;

    try {
      activeContainer = document.createElement("div");
      document.body.appendChild(activeContainer);
      activeRoot = createRoot(activeContainer);

      const renderPane = (detail: TopicDetailModel, summary: TopicSummary) => {
        act(() => {
          activeRoot!.render(
            React.createElement(TopicReaderPane, {
              summary,
              detail,
              isLoading: false,
              errorMessage: null,
              targetFloor,
              resumeScrollTop,
              highlightTargetFloor: false,
              focusTargetFooter: false,
              targetJumpNonce: 1,
              onlyOpFilter: false,
              isAuthorized: true,
              currentUser: {
                userId: 99,
                username: "me",
                displayName: "Me",
                avatarTemplate: "",
                trustLevel: 2,
              },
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
        });
      };

      renderPane(baseDetail, baseSummary);
      const scroller = activeContainer.querySelector<HTMLElement>(".lindo-reader-scroll");
      expect(scroller).not.toBeNull();
      const initialAlignCalls = scrollIntoViewSpy.mock.calls.length;

      // User reads down to scrollTop=1800 over time
      scroller!.scrollTop = 1800;

      // A live reply arrives (#16), bumping postsCount & highestPostNumber -> lastFloor 15 -> 16
      const nextDetail: TopicDetailModel = {
        ...baseDetail,
        postsCount: 16,
        highestPostNumber: 16,
        streamIds: [...baseDetail.streamIds, 1016],
        posts: [...baseDetail.posts, makePost(1016, 16)],
      };
      const nextSummary: TopicSummary = {
        ...baseSummary,
        postsCount: 16,
        replyCount: 15,
        highestPostNumber: 16,
      };

      renderPane(nextDetail, nextSummary);

      // Must preserve the user's current reading position (never jump to 0, #2, or old resumeScrollTop=120)
      expect(scroller!.scrollTop).toBe(1800);
      expect(scrollIntoViewSpy.mock.calls.length).toBe(initialAlignCalls);
      // Floor badge total still reflects the new lastFloor = 16
      expect(activeContainer.textContent).toContain("/ 16 楼");
    } finally {
      Element.prototype.scrollIntoView = origScrollIntoView;
    }
  });

  it("resolveContiguousJumpWindowPosts isolates disjoint tail jump, stitches overlaps, and restores cached head on reach", () => {
    const streamIds = Array.from({ length: 100 }, (_, i) => 1001 + i);
    const head = Array.from({ length: 20 }, (_, i) => makePost(1001 + i, i + 1));
    const tail = Array.from({ length: 20 }, (_, i) => makePost(1081 + i, 81 + i));
    const cached = new Map(head.map((p) => [p.id, p]));

    const tailJump = resolveContiguousJumpWindowPosts({
      existingPosts: head,
      anchorPosts: tail,
      streamIds,
      cachedPostsById: cached,
    });
    expect(tailJump.replace).toBe(true);
    expect(tailJump.posts.map((p) => p.postNumber)).toEqual(tail.map((p) => p.postNumber));

    const overlap = Array.from({ length: 20 }, (_, i) => makePost(1016 + i, 16 + i));
    const overlapJump = resolveContiguousJumpWindowPosts({
      existingPosts: head,
      anchorPosts: overlap,
      streamIds,
      cachedPostsById: cached,
    });
    expect(overlapJump.replace).toBe(false);
    expect(overlapJump.posts.map((p) => p.postNumber)).toEqual(
      Array.from({ length: 35 }, (_, i) => i + 1)
    );

    const mid21to40 = Array.from({ length: 20 }, (_, i) => makePost(1021 + i, 21 + i));
    const stitched = resolveContiguousJumpWindowPosts({
      existingPosts: Array.from({ length: 20 }, (_, i) => makePost(1041 + i, 41 + i)),
      anchorPosts: mid21to40,
      streamIds,
      cachedPostsById: cached,
    });
    expect(stitched.posts.map((p) => p.postNumber)).toEqual(
      Array.from({ length: 60 }, (_, i) => i + 1)
    );

    expect(
      shouldAnchorMiddleGapFromBelow({
        markerTop: 360,
        rootTop: 0,
        headerHeight: 56,
        lowerFloorNumber: 81,
        activeAnchorFloor: 20,
        scrollingUp: true,
      })
    ).toBe(true);
  });

  it("TopicReaderPane replaces disjoint window on 末楼, prefetches #61..#80 on upward wheel, and restores #1..#20 from cache on 首楼", async () => {
    const streamIds = Array.from({ length: 100 }, (_, i) => 5001 + i);
    const makeRange = (start: number, end: number) =>
      Array.from({ length: end - start + 1 }, (_, i) => makePost(5000 + start + i, start + i));
    const initialPosts = makeRange(1, 20);
    const summary: TopicSummary = {
      ...SAMPLE_SUMMARY,
      id: 9920,
      postsCount: 100,
      replyCount: 99,
      highestPostNumber: 100,
    };
    const baseDetail: TopicDetailModel = {
      id: 9920,
      title: summary.title,
      tags: [],
      views: 100,
      postsCount: 100,
      highestPostNumber: 100,
      likeCount: 5,
      bookmarked: false,
      closed: false,
      archived: false,
      notificationLevel: 1,
      opUsername: "author",
      hasSummary: false,
      streamIds,
      posts: initialPosts,
    };

    const fetchedPostBatches: number[][] = [];
    invokeMock.mockImplementation(async (cmd: string, args: any) => {
      if (cmd === "site_request") {
        const u = new URL(String(args?.url));
        if (u.pathname === "/t/9920/posts.json") {
          const ids = u.searchParams.getAll("post_ids[]").map(Number);
          fetchedPostBatches.push(ids);
          return {
            status: 200,
            body: JSON.stringify({
              post_stream: {
                posts: ids.map((id) => ({
                  id,
                  post_number: id - 5000,
                  username: "user",
                  cooked: `<p>楼层 #${id - 5000}</p>`,
                  created_at: "2026-12-20T01:00:00Z",
                })),
              },
            }),
          };
        }
      }
      return { status: 200, body: "{}" };
    });

    const origScrollIntoView = Element.prototype.scrollIntoView;
    const origClientHeight = Object.getOwnPropertyDescriptor(HTMLElement.prototype, "clientHeight");
    const origScrollHeight = Object.getOwnPropertyDescriptor(HTMLElement.prototype, "scrollHeight");
    const origGetBCR = Element.prototype.getBoundingClientRect;
    Element.prototype.scrollIntoView = () => {};
    Object.defineProperty(HTMLElement.prototype, "clientHeight", { configurable: true, get: () => 600 });
    Object.defineProperty(HTMLElement.prototype, "scrollHeight", { configurable: true, get: () => 5000 });
    Element.prototype.getBoundingClientRect = function () {
      return { top: 0, bottom: 600, left: 0, right: 800, width: 800, height: 600, x: 0, y: 0, toJSON() {} } as DOMRect;
    };

    activeContainer = document.createElement("div");
    document.body.appendChild(activeContainer);
    activeRoot = createRoot(activeContainer);

    function Harness() {
      const [detail, setDetail] = React.useState<TopicDetailModel>(baseDetail);
      const handleAppend = React.useCallback(
        (incoming: PostItemModel[], position: "before" | "after" | "replace") => {
          setDetail((prev) => {
            if (position === "replace") return { ...prev, posts: incoming };
            const map = new Map(prev.posts.map((p) => [p.id, p]));
            for (const item of incoming) map.set(item.id, item);
            return { ...prev, posts: Array.from(map.values()).sort((a, b) => a.postNumber - b.postNumber) };
          });
        },
        []
      );
      return React.createElement(TopicReaderPane, {
        summary,
        detail,
        isLoading: false,
        errorMessage: null,
        targetFloor: null,
        targetJumpNonce: 0,
        onlyOpFilter: false,
        isAuthorized: true,
        currentUser: null,
        showBackButton: false,
        onBack: () => {},
        onRefresh: () => {},
        onToggleOnlyOp: () => {},
        onAppendPosts: handleAppend,
        onOpenComposer: () => {},
        onInspectUser: () => {},
        onOpenImageLightbox: () => {},
        onNavigateTopicLink: () => {},
        onRequestGuestLogin: () => {},
        onTriggerVerify: () => {},
        onFloorSeen: () => {},
      });
    }

    try {
      await act(async () => {
        activeRoot!.render(React.createElement(Harness));
      });

      // Jump to 末楼 (#81..#100)
      act(() => {
        activeContainer!.querySelector<HTMLButtonElement>('[title="楼层导航"]')!.click();
      });
      await act(async () => {
        Array.from(activeContainer!.querySelectorAll("button")).find((b) => b.textContent === "末楼")!.click();
      });
      await act(async () => {
        await Promise.resolve();
      });

      expect(activeContainer.querySelector('[data-floor="100"]')).not.toBeNull();
      expect(activeContainer.querySelector('[data-floor="81"]')).not.toBeNull();
      expect(activeContainer.querySelector('[data-floor="20"]')).toBeNull();
      expect(fetchedPostBatches).toHaveLength(1);
      expect(fetchedPostBatches[0]).toEqual(Array.from({ length: 20 }, (_, i) => 5081 + i));

      // User scrolls up -> cancels jumpSettling immediately via wheel listener and fetches #61..#80!
      const scroller = activeContainer.querySelector<HTMLElement>(".lindo-reader-scroll")!;
      await act(async () => {
        scroller.dispatchEvent(new WheelEvent("wheel", { deltaY: -80, bubbles: true }));
        await new Promise((r) => setTimeout(r, 20));
      });
      expect(fetchedPostBatches).toHaveLength(2);
      expect(fetchedPostBatches[1]).toEqual(Array.from({ length: 20 }, (_, i) => 5061 + i));
      expect(activeContainer.querySelector('[data-floor="61"]')).not.toBeNull();
      expect(activeContainer.querySelector('[data-floor="81"]')).not.toBeNull();

      // Jump back to 首楼 -> restores cached #1..#20 synchronously with ZERO extra network fetches!
      act(() => {
        activeContainer!.querySelector<HTMLButtonElement>('[title="楼层导航"]')!.click();
      });
      await act(async () => {
        Array.from(activeContainer!.querySelectorAll("button")).find((b) => b.textContent === "首楼")!.click();
      });
      expect(activeContainer.querySelector('[data-floor="1"]')).not.toBeNull();
      expect(activeContainer.querySelector('[data-floor="20"]')).not.toBeNull();
      expect(fetchedPostBatches).toHaveLength(2);
    } finally {
      Element.prototype.scrollIntoView = origScrollIntoView;
      if (origClientHeight) Object.defineProperty(HTMLElement.prototype, "clientHeight", origClientHeight);
      if (origScrollHeight) Object.defineProperty(HTMLElement.prototype, "scrollHeight", origScrollHeight);
      Element.prototype.getBoundingClientRect = origGetBCR;
    }
  });
});
