// @vitest-environment jsdom
import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PostItemModel, TopicDetailModel, TopicSummary, UserPreferences } from "../lib/types";

const invokeMock = vi.fn();
const openUrlMock = vi.fn();

vi.mock("@tauri-apps/api/core", () => ({
  invoke: (...args: any[]) => invokeMock(...args),
}));

vi.mock("@tauri-apps/plugin-opener", () => ({
  openUrl: (...args: any[]) => openUrlMock(...args),
}));

import { TopicReaderPane } from "../components/TopicReaderPane";
import { ProfileSettingsView } from "../components/SecondaryScreens";

(globalThis as any).IS_REACT_ACT_ENVIRONMENT = true;

let host: HTMLDivElement | null = null;
let root: Root | null = null;

function mount(node: React.ReactElement): HTMLDivElement {
  unmount();
  host = document.createElement("div");
  document.body.appendChild(host);
  root = createRoot(host);
  act(() => {
    root!.render(node);
  });
  return host;
}

function rerender(node: React.ReactElement): void {
  act(() => {
    root!.render(node);
  });
}

function unmount(): void {
  if (root) {
    act(() => root!.unmount());
    root = null;
  }
  if (host) {
    host.remove();
    host = null;
  }
}

const DEFAULT_PREFS: UserPreferences = {
  themeOption: "gold",
  appearance: "dark",
  fontScale: 1,
  compactFeed: false,
  defaultSearchExpanded: false,
  splitFraction: 0.42,
  enableAnimations: true,
};

function makeTopicFixtures(): { summary: TopicSummary; detail: TopicDetailModel } {
  const post: PostItemModel = {
    id: 5001,
    topicId: 9001,
    postNumber: 1,
    username: "author",
    displayName: "Author",
    avatarTemplate: "",
    trustLevel: 2,
    isModerator: false,
    isAdmin: false,
    createdAt: "2026-12-10T10:00:00Z",
    cookedHtml: "<p>主贴正文内容</p>",
    replyCount: 0,
    likeCount: 3,
    liked: false,
    reactions: [],
    boosts: [],
    canBoost: false,
    hasBoostsField: true,
    hasCanBoostField: true,
    polls: [],
    bookmarked: false,
    canEdit: false,
    canDelete: false,
    acceptedAnswer: false,
    canAcceptAnswer: false,
  };
  const summary: TopicSummary = {
    id: 9001,
    title: "Lindo 固定帖子测试话题",
    slug: "pin-test-topic",
    postsCount: 1,
    replyCount: 0,
    views: 50,
    likeCount: 3,
    highestPostNumber: 1,
    unreadPosts: 0,
    unseen: false,
    categoryId: 4,
    categoryName: "开发调优",
    categoryColorHex: "10B981",
    tags: [],
    createdAt: "2026-12-10T10:00:00Z",
    lastPostedAt: "2026-12-10T10:00:00Z",
    pinned: false,
    closed: false,
    archived: false,
    bookmarked: false,
    originalPoster: {
      userId: 1,
      username: "author",
      name: "Author",
      avatarTemplate: "",
    },
  };
  const detail: TopicDetailModel = {
    id: 9001,
    title: "Lindo 固定帖子测试话题",
    categoryId: 4,
    categoryName: "开发调优",
    categoryColorHex: "10B981",
    tags: [],
    postsCount: 1,
    highestPostNumber: 1,
    views: 50,
    likeCount: 3,
    closed: false,
    archived: false,
    bookmarked: false,
    notificationLevel: 1,
    hasSummary: false,
    opUsername: "author",
    opDisplayName: "Author",
    streamIds: [5001],
    posts: [post],
  };
  return { summary, detail };
}

beforeEach(() => {
  invokeMock.mockReset();
  invokeMock.mockResolvedValue({});
  openUrlMock.mockReset();
  vi.stubGlobal(
    "IntersectionObserver",
    class {
      observe() {}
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
  if (!Element.prototype.scrollIntoView) {
    Object.defineProperty(Element.prototype, "scrollIntoView", {
      value: vi.fn(),
      configurable: true,
      writable: true,
    });
  }
});

afterEach(() => {
  unmount();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe("TopicReaderPane Pin button", () => {
  it("renders Pin button directly before Bookmark, toggles aria-pressed & visual state, and calls onTogglePin without network requests", () => {
    const { summary, detail } = makeTopicFixtures();
    const onTogglePin = vi.fn();

    const makeElement = (isPinned: boolean) =>
      React.createElement(TopicReaderPane, {
        summary,
        detail,
        isLoading: false,
        errorMessage: null,
        targetFloor: null,
        targetJumpNonce: 0,
        onlyOpFilter: false,
        isAuthorized: true,
        currentUser: {
          userId: 7,
          username: "tester",
          displayName: "Tester",
          avatarTemplate: "",
          trustLevel: 3,
        },
        showBackButton: false,
        onBack: vi.fn(),
        onRefresh: vi.fn(),
        onToggleOnlyOp: vi.fn(),
        onAppendPosts: vi.fn(),
        onOpenComposer: vi.fn(),
        onInspectUser: vi.fn(),
        onOpenImageLightbox: vi.fn(),
        onNavigateTopicLink: vi.fn(),
        onRequestGuestLogin: vi.fn(),
        onTriggerVerify: vi.fn(),
        onFloorSeen: vi.fn(),
        isPinned,
        onTogglePin,
      });

    const el = mount(makeElement(false));
    const pinBtn = el.querySelector<HTMLButtonElement>('button[aria-label="固定帖子到侧边栏"]')!;
    const bookmarkBtn = el.querySelector<HTMLButtonElement>('button[title="收藏主帖"]')!;
    expect(pinBtn).toBeTruthy();
    expect(bookmarkBtn).toBeTruthy();

    // Pin button sits immediately before Bookmark inside the top-right action pill
    expect(pinBtn.nextElementSibling).toBe(bookmarkBtn);
    expect(pinBtn.getAttribute("title")).toBe("固定到侧边栏");
    expect(pinBtn.getAttribute("aria-pressed")).toBe("false");
    expect(pinBtn.style.color).toBe("var(--ink-secondary)");
    const unpinnedPath = pinBtn.querySelector("path")?.getAttribute("d");

    act(() => {
      pinBtn.click();
    });
    expect(onTogglePin).toHaveBeenCalledTimes(1);
    expect(invokeMock).not.toHaveBeenCalled();

    // Active pinned state highlights in brand gold with filled pin glyph & updated labels
    rerender(makeElement(true));
    const activePinBtn = el.querySelector<HTMLButtonElement>('button[aria-label="取消固定帖子"]')!;
    expect(activePinBtn).toBeTruthy();
    expect(activePinBtn.getAttribute("title")).toBe("取消固定");
    expect(activePinBtn.getAttribute("aria-pressed")).toBe("true");
    expect(activePinBtn.style.color).toBe("var(--brand-gold)");
    expect(activePinBtn.nextElementSibling).toBe(
      el.querySelector<HTMLButtonElement>('button[title="收藏主帖"]')
    );
    const pinnedPath = activePinBtn.querySelector("path")?.getAttribute("d");
    expect(pinnedPath).toBeTruthy();
    expect(pinnedPath).not.toBe(unpinnedPath);
  });
});

describe("ProfileSettingsView Feedback modal & Pinned Topics sub-sheet", () => {
  function mountProfile(overrides: Partial<React.ComponentProps<typeof ProfileSettingsView>> = {}) {
    const props: React.ComponentProps<typeof ProfileSettingsView> = {
      isAuthorized: true,
      isDark: true,
      currentUser: {
        userId: 7,
        username: "tester",
        displayName: "Tester",
        avatarTemplate: "",
        trustLevel: 3,
      },
      savedAccounts: [],
      preferences: DEFAULT_PREFS,
      readFloors: {},
      drafts: {},
      knownTopics: [],
      onUpdatePreferences: vi.fn(),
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
      onStartPm: vi.fn(),
      pinnedTopics: [],
      onUnpinTopic: vi.fn(),
      onMovePinnedTopic: vi.fn(),
      ...overrides,
    };
    const el = mount(React.createElement(ProfileSettingsView, props));
    return { el, props };
  }

  function findButton(container: HTMLElement, text: string): HTMLButtonElement {
    const btn = Array.from(container.querySelectorAll<HTMLButtonElement>("button")).find((b) =>
      b.textContent?.includes(text)
    );
    expect(btn, `button containing "${text}"`).toBeTruthy();
    return btn!;
  }

  it("renders all 3 structured Feedback rows and routes topic 3328943, native PM @jedilus, and GitHub Issues cleanly", () => {
    const { el, props } = mountProfile();

    // Top 4 Profile shortcuts remain untouched (no 我的发帖 added)
    const shortcuts = el.querySelector('[role="group"][aria-label="快捷入口"]')!;
    expect(Array.from(shortcuts.querySelectorAll("button"), (b) => b.textContent)).toEqual([
      "收藏",
      "历史",
      "草稿",
      "活动",
    ]);

    // 1. Open modal and click 社区主贴与更新日志 -> opens topic 3328943 in-app
    act(() => findButton(el, "问题与建议反馈").click());
    const dialog = el.querySelector<HTMLElement>('[role="dialog"]')!;
    expect(dialog).toBeTruthy();
    expect(dialog.textContent).toContain("欢迎通过以下方式查看更新日志、反馈问题或交流建议：");
    expect(dialog.textContent).toContain("社区主贴与更新日志");
    expect(dialog.textContent).toContain("私信作者 @jedilus");
    expect(dialog.textContent).toContain("前往 GitHub Issues");

    act(() => findButton(dialog, "社区主贴与更新日志").click());
    expect(props.onOpenTopicById).toHaveBeenCalledExactlyOnceWith(
      3328943,
      "Lindo 社区主贴与更新日志"
    );
    expect(el.querySelector('[role="dialog"]')).toBeNull();

    // 2. Reopen modal and click 私信作者 @jedilus -> calls onStartPm("jedilus")
    act(() => findButton(el, "问题与建议反馈").click());
    const dialog2 = el.querySelector<HTMLElement>('[role="dialog"]')!;
    act(() => findButton(dialog2, "私信作者 @jedilus").click());
    expect(props.onStartPm).toHaveBeenCalledExactlyOnceWith("jedilus");
    expect(props.onInspectUser).not.toHaveBeenCalled();
    expect(el.querySelector('[role="dialog"]')).toBeNull();

    // 3. Reopen modal and click 前往 GitHub Issues -> calls openUrl
    act(() => findButton(el, "问题与建议反馈").click());
    const dialog3 = el.querySelector<HTMLElement>('[role="dialog"]')!;
    act(() => findButton(dialog3, "前往 GitHub Issues").click());
    expect(openUrlMock).toHaveBeenCalledExactlyOnceWith("https://github.com/lucaslus/LinDo/issues");
    expect(el.querySelector('[role="dialog"]')).toBeNull();

    // 4. Escape dismisses the modal cleanly
    act(() => findButton(el, "问题与建议反馈").click());
    expect(el.querySelector('[role="dialog"]')).toBeTruthy();
    act(() => {
      window.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true }));
    });
    expect(el.querySelector('[role="dialog"]')).toBeNull();
  });

  it("falls back to onInspectUser('jedilus') when onStartPm is omitted", () => {
    const { el, props } = mountProfile({ onStartPm: undefined });
    act(() => findButton(el, "问题与建议反馈").click());
    const dialog = el.querySelector<HTMLElement>('[role="dialog"]')!;
    act(() => findButton(dialog, "私信作者 @jedilus").click());
    expect(props.onInspectUser).toHaveBeenCalledExactlyOnceWith("jedilus");
  });

  it("does NOT duplicate 固定帖子 row inside Profile -> 社区与账号 (managed solely via always-visible SideRail)", () => {
    const { el } = mountProfile({
      pinnedTopics: [
        { topicId: 1001, title: "常看技术周报", categoryName: "开发调优", pinnedAt: 100 },
        { topicId: 2002, title: "社区公告汇总", categoryName: "搞七捻三", pinnedAt: 200 },
      ],
    });

    expect(el.textContent).toContain("社区与账号");
    expect(el.textContent).toContain("社区徽章墙");
    expect(
      Array.from(el.querySelectorAll("button")).find((b) => b.textContent?.includes("固定帖子"))
    ).toBeUndefined();
    expect(invokeMock).not.toHaveBeenCalled();
  });
});
