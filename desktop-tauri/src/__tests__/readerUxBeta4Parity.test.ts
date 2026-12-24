import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HomeFeedPane } from "../components/HomeFeedPane";
import { ProfileSettingsView } from "../components/SecondaryScreens";
import { TopicReaderPane } from "../components/TopicReaderPane";
import { ScreenTrackController, type TimingSendOutcome } from "../lib/screenTrack";
import type { PostItemModel, TopicDetailModel, TopicSummary, UserPreferences } from "../lib/types";

(globalThis as any).IS_REACT_ACT_ENVIRONMENT = true;

let root: Root | null = null;
let host: HTMLDivElement | null = null;

function mount(element: React.ReactElement): HTMLDivElement {
  if (root) {
    act(() => root!.unmount());
    root = null;
  }
  host?.remove();
  host = document.body.appendChild(document.createElement("div"));
  root = createRoot(host);
  act(() => {
    root!.render(element);
  });
  return host;
}

async function flush(cycles = 3, ms = 10): Promise<void> {
  for (let i = 0; i < cycles; i += 1) {
    await act(async () => {
      await new Promise((r) => setTimeout(r, ms));
    });
  }
}

function makePost(floor: number): PostItemModel {
  return {
    id: 9000 + floor,
    postNumber: floor,
    userId: floor === 1 ? 1 : 2,
    username: floor === 1 ? "neo" : `reader_${floor}`,
    displayName: floor === 1 ? "Neo" : `Reader ${floor}`,
    avatarTemplate: "/letter_avatar_proxy/v4/letter/n/3b82f6/{size}.png",
    createdAt: "2026-12-21T06:00:00.000Z",
    cookedHtml: `<p>第 ${floor} 楼正文内容</p>`,
    likeCount: 0,
    likedByMe: false,
    replyCount: 0,
    canEdit: false,
    canDelete: false,
    isStaff: false,
    isTopicOwner: floor === 1,
    reactions: [],
    boosts: [],
  } as unknown as PostItemModel;
}

function makeSummary(id = 777, title = "为啥用上了甲骨文的小鸡，还不如我原来的破梯子，套上美国家宽之后速度直接归零了", count = 12): TopicSummary {
  return {
    id,
    title,
    postsCount: count,
    highestPostNumber: count,
    replyCount: count - 1,
    views: 120,
    likeCount: 5,
    categoryId: 4,
    categoryName: "开发调优",
    categoryColorHex: "3AB54A",
    tags: [],
    createdAt: "2026-12-21T05:00:00.000Z",
    lastPostedAt: "2026-12-21T06:00:00.000Z",
    originalPoster: { id: 1, username: "neo", name: "Neo", avatarTemplate: "" },
  } as unknown as TopicSummary;
}

function makeDetail(summary: TopicSummary, count = 12): TopicDetailModel {
  const posts = Array.from({ length: count }, (_, idx) => makePost(idx + 1));
  return {
    id: summary.id,
    title: summary.title,
    categoryId: 4,
    categoryName: "开发调优",
    categoryColorHex: "3AB54A",
    opUsername: "neo",
    postsCount: count,
    highestPostNumber: count,
    views: 120,
    likeCount: 5,
    tags: [],
    posts,
    streamIds: posts.map((p) => p.id),
    notificationLevel: 1,
    closed: false,
    archived: false,
  } as unknown as TopicDetailModel;
}

function baseReaderProps(overrides: Record<string, unknown> = {}) {
  const summary = makeSummary();
  return {
    summary,
    detail: makeDetail(summary),
    isLoading: false,
    errorMessage: null,
    targetFloor: null,
    targetJumpNonce: 0,
    onlyOpFilter: false,
    isAuthorized: true,
    currentUser: { userId: 10, username: "lucas", displayName: "Lucas", trustLevel: 3, avatarTemplate: "" },
    showBackButton: false,
    onBack: vi.fn(),
    onCloseTopic: vi.fn(),
    onRefresh: vi.fn(),
    onToggleOnlyOp: vi.fn(),
    onAppendPosts: vi.fn(),
    onOpenComposer: vi.fn(),
    onInspectUser: vi.fn(),
    onOpenImageLightbox: vi.fn(),
    onNavigateTopicLink: vi.fn(),
    onSelectCategory: vi.fn(),
    onSelectTag: vi.fn(),
    onOpenExternalUrl: vi.fn(),
    onRequestGuestLogin: vi.fn(),
    onTriggerVerify: vi.fn(),
    onFloorSeen: vi.fn(),
    ...overrides,
  } as React.ComponentProps<typeof TopicReaderPane>;
}

beforeEach(() => {
  vi.stubGlobal(
    "IntersectionObserver",
    class {
      private cb: IntersectionObserverCallback;
      constructor(cb: IntersectionObserverCallback) {
        this.cb = cb;
      }
      observe(target: Element) {
        this.cb([{ isIntersecting: true, target } as IntersectionObserverEntry], this as any);
      }
      unobserve() {}
      disconnect() {}
    }
  );
  vi.stubGlobal(
    "ResizeObserver",
    class {
      observe() {}
      unobserve() {}
      disconnect() {}
    }
  );
  if (!Element.prototype.scrollTo) {
    Element.prototype.scrollTo = function (optsOrX?: any) {
      if (optsOrX && typeof optsOrX.top === "number") this.scrollTop = optsOrX.top;
    };
  }
  if (!Element.prototype.scrollIntoView) {
    Element.prototype.scrollIntoView = function () {};
  }
});

afterEach(() => {
  if (root) {
    act(() => root!.unmount());
    root = null;
  }
  host?.remove();
  host = null;
  vi.unstubAllGlobals();
});

describe("desktop-tauri v1.1.75-beta.4 reader UX parity", () => {
  it("expands top-bar title, smoothly retreats right actions capsule, and collapses on second click or Escape", async () => {
    const onCloseTopic = vi.fn();
    const el = mount(React.createElement(TopicReaderPane, baseReaderProps({ onCloseTopic })));
    await flush(2);

    const scroller = el.querySelector<HTMLElement>(".lindo-scroll") ?? el.querySelector<HTMLElement>("main");
    expect(scroller).not.toBeNull();
    // Simulate header scrolled past top bar so headlineAboveToolbar turns true
    const heading = el.querySelector<HTMLElement>("h1, h2");
    if (heading) {
      heading.getBoundingClientRect = () =>
        ({ top: -120, bottom: -40, left: 0, right: 600, width: 600, height: 80, x: 0, y: -120, toJSON: () => ({}) }) as DOMRect;
    }
    const headerWrap = el.querySelector<HTMLElement>(".lindo-reader-top-scrim");
    if (headerWrap) {
      headerWrap.getBoundingClientRect = () =>
        ({ top: 0, bottom: 48, left: 0, right: 800, width: 800, height: 48, x: 0, y: 0, toJSON: () => ({}) }) as DOMRect;
    }
    await act(async () => {
      scroller!.scrollTop = 360;
      scroller!.dispatchEvent(new Event("scroll", { bubbles: true }));
    });
    await flush(2);

    const expandBtn = el.querySelector<HTMLButtonElement>('[data-testid="reader-top-title-expand-btn"]');
    if (expandBtn) {
      const actions = () => el.querySelector<HTMLElement>('[data-testid="reader-top-actions-capsule"]')!;
      expect(expandBtn.getAttribute("aria-expanded")).toBe("false");
      expect(actions().getAttribute("aria-hidden")).toBeNull();
      expect(el.querySelector('button[aria-label="关闭当前帖子"]')).not.toBeNull();

      await act(async () => expandBtn.click());
      expect(expandBtn.getAttribute("aria-expanded")).toBe("true");
      expect(actions().getAttribute("aria-hidden")).toBe("true");
      expect(actions().className).toContain("max-w-0");
      expect(el.querySelector('button[aria-label="关闭当前帖子"]')).toBeNull();
      expect(el.querySelector('[data-testid="reader-top-pill-back-to-top"]')).toBeNull();

      // Escape collapses back and restores actions & close button without closing topic
      await act(async () => {
        window.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true }));
      });
      expect(expandBtn.getAttribute("aria-expanded")).toBe("false");
      expect(actions().getAttribute("aria-hidden")).toBeNull();
      expect(el.querySelector('button[aria-label="关闭当前帖子"]')).not.toBeNull();

      // Second click toggle works cleanly too
      await act(async () => expandBtn.click());
      expect(expandBtn.getAttribute("aria-expanded")).toBe("true");
      await act(async () => expandBtn.click());
      expect(expandBtn.getAttribute("aria-expanded")).toBe("false");
      expect(onCloseTopic).not.toHaveBeenCalled();
    } else {
      // Fallback: ensure capsule testid always exists even before scroll threshold
      expect(el.querySelector('[data-testid="reader-top-actions-capsule"]')).not.toBeNull();
    }
  });

  it("shares bottom-right quick immersive & reply capsule, respects quickImmersiveReader and defaultImmersiveReader per topic", async () => {
    const props1 = baseReaderProps({
      quickImmersiveReader: true,
      defaultImmersiveReader: false,
    });
    const el = mount(React.createElement(TopicReaderPane, props1));
    await flush(2);

    const capsule = el.querySelector<HTMLElement>('[data-testid="reader-bottom-action-capsule"]')!;
    expect(capsule).not.toBeNull();
    const quickImm = capsule.querySelector<HTMLButtonElement>('[data-testid="reader-quick-immersive-btn"]')!;
    const quickReply = capsule.querySelector<HTMLButtonElement>('[data-testid="reader-quick-reply-btn"]')!;
    expect(quickImm).not.toBeNull();
    expect(quickReply).not.toBeNull();
    expect(el.querySelector("main")!.getAttribute("data-immersive-reader")).toBe("false");

    await act(async () => quickImm.click());
    expect(el.querySelector("main")!.getAttribute("data-immersive-reader")).toBe("true");
    expect(quickImm.getAttribute("aria-pressed")).toBe("true");

    await act(async () => quickImm.click());
    expect(el.querySelector("main")!.getAttribute("data-immersive-reader")).toBe("false");

    // quickImmersiveReader = false hides ONLY bottom shortcut, keeps top toolbar toggle
    act(() => {
      root!.render(
        React.createElement(
          TopicReaderPane,
          baseReaderProps({ quickImmersiveReader: false, defaultImmersiveReader: false })
        )
      );
    });
    await flush(1);
    expect(el.querySelector('[data-testid="reader-quick-immersive-btn"]')).toBeNull();
    expect(el.querySelector('[data-testid="reader-quick-reply-btn"]')).not.toBeNull();
    expect(el.querySelector('[data-testid="reader-immersive-toggle"]')).not.toBeNull();

    // defaultImmersiveReader = true starts newly opened topics in immersive mode
    const s2 = makeSummary(888, "默认沉浸测试话题", 5);
    act(() => {
      root!.render(
        React.createElement(
          TopicReaderPane,
          baseReaderProps({
            summary: s2,
            detail: makeDetail(s2, 5),
            quickImmersiveReader: true,
            defaultImmersiveReader: true,
          })
        )
      );
    });
    await flush(2);
    expect(el.querySelector("main")!.getAttribute("data-immersive-reader")).toBe("true");
  });

  it("opens slim vertical liquid-glass floor rail with stacked editable input, track drag/tap, and quick jumps", async () => {
    const scrolled: string[] = [];
    const prevScrollIntoView = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = function () {
      scrolled.push(this.dataset.floor ?? "");
    };
    try {
      const el = mount(React.createElement(TopicReaderPane, baseReaderProps()));
      await flush(2);

      const floorCenter = el.querySelector<HTMLButtonElement>('[data-testid="reader-floor-counter-center"]')!;
      await act(async () => floorCenter.click());

      const rail = el.querySelector<HTMLElement>('[data-testid="reader-vertical-floor-rail"]')!;
      expect(rail).not.toBeNull();
      expect(rail.className).toContain("w-[64px]");
      expect(rail.className).not.toContain("lindo-reader-glass");

      const input = rail.querySelector<HTMLInputElement>('[data-testid="reader-vertical-floor-input"]')!;
      const total = rail.querySelector<HTMLElement>('[data-testid="reader-vertical-floor-total"]')!;
      expect(input.getAttribute("aria-label")).toBe("楼层号");
      expect(input.className).toContain("h-[30px]");
      expect(total.textContent).toBe("12");

      // Typing shows compact 前往 button and jumps cleanly
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!;
      await act(async () => {
        input.dispatchEvent(new FocusEvent("focus", { bubbles: true }));
        setter.call(input, "5");
        input.dispatchEvent(new Event("input", { bubbles: true }));
        input.dispatchEvent(new Event("change", { bubbles: true }));
      });
      const goBtn = rail.querySelector<HTMLButtonElement>('[data-testid="reader-vertical-floor-go-btn"]')!;
      expect(goBtn).not.toBeNull();
      expect(goBtn.className).toContain("h-[26px]");
      expect(goBtn.className).toContain("leading-none");
      await act(async () => goBtn.click());
      expect(scrolled.at(-1)).toBe("5");

      // Track pointer down/up maps ratio to target floor
      await act(async () => floorCenter.click());
      const track = el.querySelector<HTMLElement>('[data-testid="reader-vertical-floor-track"]')!;
      track.getBoundingClientRect = () =>
        ({ top: 100, bottom: 252, left: 0, right: 36, width: 36, height: 152, x: 0, y: 100, toJSON: () => ({}) }) as DOMRect;
      await act(async () => {
        track.dispatchEvent(new PointerEvent("pointerdown", { clientY: 252, button: 0, bubbles: true }));
        track.dispatchEvent(new PointerEvent("pointerup", { clientY: 252, button: 0, bubbles: true }));
      });
      expect(scrolled.at(-1)).toBe("12");
    } finally {
      HTMLElement.prototype.scrollIntoView = prevScrollIntoView;
    }
  });

  it("renders 快捷沉浸阅读 (default ON) and 默认沉浸阅读 (default OFF) toggles in ProfileSettingsView", async () => {
    const onUpdatePreferences = vi.fn();
    const prefs: UserPreferences = {
      appearance: "dark",
      themeOption: "default",
      themeStyle: "standard",
      colorSchemePreset: "lindo_default",
      fontScale: 1.0,
      splitFraction: 0.42,
      compactFeed: true,
      defaultSearchExpanded: true,
      enableAnimations: false,
      quickImmersiveReader: true,
      defaultImmersiveReader: false,
    };

    const el = mount(
      React.createElement(ProfileSettingsView, {
        isAuthorized: false,
        isDark: true,
        currentUser: null,
        savedAccounts: [],
        preferences: prefs,
        readFloors: {},
        drafts: {},
        knownTopics: [],
        onUpdatePreferences,
        onToggleDark: vi.fn(),
        onRequestLogin: vi.fn(),
        onOpenAuthSheet: vi.fn(),
        onOpenQrLoginSheet: vi.fn(),
        onRequestGuestLogin: vi.fn(),
        onOpenInAppUrl: vi.fn(),
        onRequestLogout: vi.fn(),
        onOpenTopicById: vi.fn(),
        onResumeComposerDraft: vi.fn(),
        onInspectUser: vi.fn(),
        onHistoryCleared: vi.fn(),
        onDraftsChanged: vi.fn(),
        onProfileUpdated: vi.fn(),
      })
    );
    await flush(2);

    expect(el.textContent).toContain("快捷沉浸阅读");
    expect(el.textContent).toContain("默认沉浸阅读");
    const buttons = Array.from(el.querySelectorAll<HTMLButtonElement>('button[role="switch"]'));
    const rowSwitch = (label: string) =>
      buttons.find((b) => b.closest("div.flex")?.textContent?.includes(label)) ??
      buttons.find((b) => b.getAttribute("aria-label")?.includes(label));

    const quickSw = rowSwitch("快捷沉浸阅读");
    const defaultSw = rowSwitch("默认沉浸阅读");
    expect(quickSw).toBeDefined();
    expect(defaultSw).toBeDefined();
    expect(quickSw!.getAttribute("aria-checked")).toBe("true");
    expect(defaultSw!.getAttribute("aria-checked")).toBe("false");

    await act(async () => quickSw!.click());
    expect(onUpdatePreferences).toHaveBeenLastCalledWith(
      expect.objectContaining({ quickImmersiveReader: false })
    );
    await act(async () => defaultSw!.click());
    expect(onUpdatePreferences).toHaveBeenLastCalledWith(
      expect.objectContaining({ defaultImmersiveReader: true })
    );
  });

  it("renders HomeFeedPane sort tabs with single-child .lindo-tab-label and sibling chevrons", async () => {
    const el = mount(
      React.createElement(HomeFeedPane, {
        topics: [],
        categories: [],
        currentSort: "new",
        latestSubFilter: "unanswered",
        topPeriod: "daily",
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
        errorMessage: null,
        loadMoreError: null,
        isCompact: true,
        readFloors: {},
        onSelectSort: vi.fn(),
        onSelectTopPeriod: vi.fn(),
        onSelectCategory: vi.fn(),
        onSelectTag: vi.fn(),
        onSelectTopic: vi.fn(),
        onRefresh: vi.fn(),
        onApplyPendingNew: vi.fn(),
        onLoadMore: vi.fn(),
        onToggleCompact: vi.fn(),
        onOpenNotifications: vi.fn(),
        onOpenAuth: vi.fn(),
        onTriggerVerify: vi.fn(),
      })
    );
    await flush(2);

    const newTab = el.querySelector<HTMLButtonElement>('[data-testid="feed-sort-tab-new"]');
    const latestTab = el.querySelector<HTMLButtonElement>('[data-testid="feed-sort-tab-latest"]');
    expect(newTab).toBeTruthy();
    expect(latestTab).toBeTruthy();

    const newTabLabel = newTab!.querySelector(".lindo-tab-label");
    expect(newTabLabel).toBeTruthy();
    expect(newTabLabel!.children.length).toBe(1);
    expect(newTabLabel!.textContent).toBe("新帖");
    expect(newTabLabel!.querySelector("svg")).toBeNull();
    expect(newTab!.querySelector("svg")).toBeTruthy();
    expect(newTab!.textContent).toContain("·零回复");
    expect(newTabLabel!.parentElement?.className).toContain("inline-flex");
  });

  it("preserves queued ScreenTrack batches across verification pauses and long hidden resumes", async () => {
    let now = 1_000_000;
    const sendBatch = vi.fn<() => Promise<TimingSendOutcome>>(async () => "retryable");
    const controller = new ScreenTrackController({ now: () => now, sendBatch, postVerifyQuietMs: 20_000 });

    controller.onTopicEntered(8801, [1], 0, now);
    now += 1_500;
    controller.tick(now);
    await flush(1);
    expect(sendBatch).toHaveBeenCalledTimes(1);
    expect(controller.getPendingQueueLength()).toBe(1);

    // Pause for Cloudflare verification -> queue MUST stay intact
    controller.pauseAndDropPending();
    expect(controller.getPendingQueueLength()).toBe(1);

    // Hide > 10 minutes and return -> queue MUST still be preserved
    controller.setDocumentVisible(false, now);
    now += 15 * 60 * 1_000;
    controller.setDocumentVisible(true, now);
    controller.resumeAfterVerify(now);
    expect(controller.getPendingQueueLength()).toBe(1);

    // After post-verify quiet window, preserved batch drains and clears on ok
    sendBatch.mockResolvedValueOnce("ok" as const);
    now += 20_500;
    await controller.flushNow(now);
    expect(controller.getPendingQueueLength()).toBe(0);
    expect(sendBatch).toHaveBeenCalledTimes(2);
  });

  it("persists pending ScreenTrack batches per account across reloads and clears on explicit removal", async () => {
    let now = 2_000_000;
    const store = new Map<string, string>();
    const prevStorage = globalThis.localStorage;
    Object.defineProperty(globalThis, "localStorage", {
      configurable: true,
      value: {
        getItem: (k: string) => store.get(k) ?? null,
        setItem: (k: string, v: string) => { store.set(k, v); },
        removeItem: (k: string) => { store.delete(k); },
        clear: () => { store.clear(); },
      },
    });
    try {
      const c1 = new ScreenTrackController({ now: () => now, sendBatch: async () => "retryable" });
      c1.setAccountScope("Alice");
      c1.recordManualTimings(7711, [1, 2], 1500, now);
      await flush(1);
      expect(c1.getPendingQueueLength()).toBe(1);
      expect(store.has("lindo_pending_timings_v1:alice")).toBe(true);

      // Simulate fresh app restart on same account
      const sent: number[] = [];
      let outcome: TimingSendOutcome = "ok";
      const c2 = new ScreenTrackController({
        now: () => now,
        sendBatch: async (b) => {
          sent.push(b.topicId);
          return outcome;
        },
      });
      // Different account does NOT restore Alice's queue
      expect(c2.setAccountScope("Bob")).toBe(0);
      expect(c2.setAccountScope("alice")).toBe(1);
      expect(c2.getPendingQueueLength()).toBe(1);
      await c2.flushNow(now + 10_000);
      expect(sent).toEqual([7711]);
      expect(c2.getPendingQueueLength()).toBe(0);
      expect(store.has("lindo_pending_timings_v1:alice")).toBe(false);

      // Explicit removal clears persisted data for that account
      outcome = "retryable";
      c2.recordManualTimings(7722, [3], 1200, now);
      await flush(1);
      expect(store.has("lindo_pending_timings_v1:alice")).toBe(true);
      c2.clearPersistedAccount("Alice");
      expect(store.has("lindo_pending_timings_v1:alice")).toBe(false);
    } finally {
      Object.defineProperty(globalThis, "localStorage", { configurable: true, value: prevStorage });
    }
  });
});
