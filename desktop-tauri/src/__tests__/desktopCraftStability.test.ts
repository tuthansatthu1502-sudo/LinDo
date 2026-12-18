import fs from "node:fs";
import path from "node:path";
import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PostItemModel, TopicDetailModel, TopicSummary } from "../lib/types";

const invokeMock = vi.fn();
const openUrlMock = vi.fn();

vi.mock("@tauri-apps/api/core", () => ({
  invoke: (...args: any[]) => invokeMock(...args),
}));

vi.mock("@tauri-apps/api/webview", () => ({
  getCurrentWebview: () => ({
    onDragDropEvent: vi.fn().mockResolvedValue(() => {}),
  }),
}));

vi.mock("@tauri-apps/api/window", () => ({
  getCurrentWindow: () => ({
    startDragging: vi.fn(),
    toggleMaximize: vi.fn(),
  }),
}));

vi.mock("@tauri-apps/plugin-opener", () => ({
  openUrl: (...args: any[]) => openUrlMock(...args),
}));

import { fetchTopicFeed } from "../lib/api";
import { SideRail } from "../components/SideRail";
import { TopicReaderPane } from "../components/TopicReaderPane";
import { isReactionOrBoostNotification } from "../components/SecondaryScreens";

(globalThis as any).IS_REACT_ACT_ENVIRONMENT = true;

const SRC_ROOT = path.resolve(__dirname, "..");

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

function mountElement(node: React.ReactElement): HTMLDivElement {
  unmountActive();
  activeContainer = document.createElement("div");
  document.body.appendChild(activeContainer);
  activeRoot = createRoot(activeContainer);
  act(() => {
    activeRoot!.render(node);
  });
  return activeContainer;
}

function walkComponentFiles(dir: string): string[] {
  const results: string[] = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === "__tests__" || entry.name === "node_modules") continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...walkComponentFiles(full));
    } else if (/\.tsx$/.test(entry.name)) {
      results.push(full);
    }
  }
  return results;
}

function makeSummary(): TopicSummary {
  return {
    id: 4242,
    title: "Desktop Native Craft Stability Topic",
    slug: "desktop-native-craft",
    postsCount: 2,
    replyCount: 1,
    views: 120,
    likeCount: 0,
    highestPostNumber: 2,
    unreadPosts: 0,
    unseen: false,
    categoryId: 1,
    categoryName: "开发调优",
    categoryColorHex: "#3B82F6",
    tags: [],
    createdAt: "2026-11-26T00:00:00Z",
    lastPostedAt: "2026-11-26T00:10:00Z",
    pinned: false,
    closed: false,
    archived: false,
    bookmarked: false,
    originalPoster: {
      userId: 1,
      username: "opuser",
      name: "OP User",
      avatarTemplate: "",
    },
  };
}

function readerProps() {
  const summary = makeSummary();
  return {
    summary,
    isLoading: false,
    errorMessage: null,
    targetFloor: null,
    targetJumpNonce: 0,
    onlyOpFilter: false,
    isAuthorized: true,
    isDark: true,
    currentUser: {
      userId: 99,
      username: "viewer",
      displayName: "Viewer",
      avatarTemplate: "",
      trustLevel: 2,
    },
    onRefresh: vi.fn().mockResolvedValue(undefined),
    onToggleOnlyOp: vi.fn(),
    onAppendPosts: vi.fn(),
    onUpdateDetail: vi.fn(),
    onRemovePost: vi.fn(),
    onOpenComposer: vi.fn(),
    onInspectUser: vi.fn(),
    onOpenImageLightbox: vi.fn(),
    onNavigateTopicLink: vi.fn(),
    onRequestGuestLogin: vi.fn(),
    onTriggerVerify: vi.fn(),
    showBackButton: false,
    onBack: vi.fn(),
    onFloorSeen: vi.fn(),
  };
}

function makePost(overrides: Partial<PostItemModel> = {}): PostItemModel {
  return {
    id: 2002,
    topicId: 4242,
    postNumber: 2,
    username: "alice",
    displayName: "Alice",
    avatarTemplate: "",
    trustLevel: 2,
    isModerator: false,
    isAdmin: false,
    cookedHtml: "<p>Only apple can do</p>",
    createdAt: "2026-11-26T00:05:00Z",
    likeCount: 0,
    liked: false,
    bookmarked: false,
    replyCount: 0,
    reactions: [],
    boosts: [],
    polls: [],
    canEdit: false,
    canDelete: false,
    acceptedAnswer: false,
    canAcceptAnswer: false,
    ...overrides,
  };
}

function makeDetail(replyPost: PostItemModel): TopicDetailModel {
  return {
    id: 4242,
    title: "Desktop Native Craft Stability Topic",
    categoryId: 1,
    categoryName: "开发调优",
    categoryColorHex: "#3B82F6",
    tags: [],
    postsCount: 2,
    views: 120,
    likeCount: replyPost.likeCount,
    bookmarked: false,
    closed: false,
    archived: false,
    notificationLevel: 1,
    streamIds: [2001, 2002],
    opUsername: "opuser",
    hasSummary: false,
    posts: [
      makePost({
        id: 2001,
        postNumber: 1,
        username: "opuser",
        displayName: "OP User",
        cookedHtml: "<p>Main topic body</p>",
      }),
      replyPost,
    ],
  };
}

describe("Desktop Native Craft & Zero-Layout-Jitter Stability", () => {
  beforeEach(() => {
    invokeMock.mockReset();
    openUrlMock.mockReset();
  });

  afterEach(() => {
    unmountActive();
    vi.restoreAllMocks();
  });

  it("eliminates press-wobble scale() and transition-all across desktop TSX chrome", () => {
    const scalePat =
      /\b(?:group-)?(?:hover|active):scale(?:-|\[\d)|\bscale-(?:90|95|105|110|115|125)\b/;
    const transitionAllPat = /\btransition-all\b/;
    const scaleOffenders: string[] = [];
    const transitionAllOffenders: string[] = [];

    for (const file of walkComponentFiles(SRC_ROOT)) {
      const lines = fs.readFileSync(file, "utf8").split("\n");
      lines.forEach((line, idx) => {
        const trimmed = line.trim();
        if (trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*")) {
          return;
        }
        if (scalePat.test(line)) {
          scaleOffenders.push(`${path.relative(SRC_ROOT, file)}:${idx + 1}: ${trimmed}`);
        }
        if (transitionAllPat.test(line)) {
          transitionAllOffenders.push(`${path.relative(SRC_ROOT, file)}:${idx + 1}: ${trimmed}`);
        }
      });
    }

    expect(scaleOffenders).toEqual([]);
    expect(transitionAllOffenders).toEqual([]);
  });

  it("eliminates conditional border-none <-> border-solid and mismatched border-width toggles", () => {
    const borderNoneTogglePat =
      /border(?:Top|Bottom|Left|Right)?:\s*[^,\n]*\?[^,\n]*solid[^,\n]*:\s*["']none["']|border(?:Top|Bottom|Left|Right)?:\s*[^,\n]*\?[^,\n]*["']none["'][^,\n]*solid/i;
    const offenders: string[] = [];

    for (const file of walkComponentFiles(SRC_ROOT)) {
      const text = fs.readFileSync(file, "utf8");
      if (borderNoneTogglePat.test(text)) {
        offenders.push(path.relative(SRC_ROOT, file));
      }
    }

    const readerSrc = fs.readFileSync(
      path.join(SRC_ROOT, "components/TopicReaderPane.tsx"),
      "utf8"
    );
    expect(offenders).toEqual([]);
    expect(readerSrc).not.toContain('"0.6px solid #EF4444"');
    expect(readerSrc).not.toContain('"4px solid var(--brand-gold)"');
  });

  it("locks TopicReader floor action row margin & height identically when toggling Like 0 -> 1", () => {
    const commonProps = readerProps();

    // State A: 0 reactions, 0 likes
    const container0 = mountElement(
      React.createElement(TopicReaderPane, {
        ...commonProps,
        detail: makeDetail(makePost({ liked: false, likeCount: 0, reactions: [] })),
      })
    );
    const floor2Before = container0.querySelector<HTMLElement>('[data-floor="2"]');
    const actionsBefore = floor2Before?.querySelector<HTMLElement>('[data-floor-actions="1"]');
    expect(actionsBefore).not.toBeNull();
    expect(actionsBefore?.className).toContain("min-h-[28px]");
    expect(actionsBefore?.className).toContain("mt-1.5");
    expect(actionsBefore?.className).not.toContain("mt-0.5");
    expect(actionsBefore?.className).toContain("select-none");

    const heartBefore = floor2Before?.querySelector<HTMLButtonElement>('button[title="点赞"]');
    expect(heartBefore).not.toBeNull();
    expect(heartBefore?.className).toContain("h-[26px]");
    expect(heartBefore?.className).toContain("w-[26px]");

    // State B: 1 heart reaction after clicking Like
    const container1 = mountElement(
      React.createElement(TopicReaderPane, {
        ...commonProps,
        detail: makeDetail(
          makePost({
            liked: true,
            likeCount: 1,
            currentUserReaction: "heart",
            reactions: [{ id: "heart", count: 1 }],
          })
        ),
      })
    );
    const floor2After = container1.querySelector<HTMLElement>('[data-floor="2"]');
    const actionsAfter = floor2After?.querySelector<HTMLElement>('[data-floor-actions="1"]');
    expect(actionsAfter).not.toBeNull();
    // Exact same container margin & min-height classes -> 0px vertical jump
    expect(actionsAfter?.className).toBe(actionsBefore?.className);

    const heartPill = floor2After?.querySelector<HTMLButtonElement>('button[title=":heart:"]');
    expect(heartPill).not.toBeNull();
    expect(heartPill?.className).toContain("h-[24px]");
    expect(heartPill?.className).toContain("leading-none");
    expect(heartPill?.className).toContain("box-border");
    expect(heartPill?.className).toContain("tabular-nums");
    expect(heartPill?.style.border).toContain("0.5px solid");

    const heartAfter = floor2After?.querySelector<HTMLButtonElement>('button[title="取消赞"]');
    expect(heartAfter).not.toBeNull();
    expect(heartAfter?.className).toContain("h-[26px]");
    expect(heartAfter?.className).toContain("w-[26px]");
  });

  it("passes the archive link from a system PM to the signed-in site window", () => {
    const props = readerProps();
    const onOpenInAppUrl = vi.fn();
    const detail = makeDetail(makePost());
    detail.archetype = "private_message";
    detail.posts[0] = makePost({
      id: 2001, postNumber: 1, username: "system",
      cookedHtml: '<p><a class="attachment" href="/uploads/short-url/example.zip">user_archive-example.zip</a> (208 KB)</p>',
    });
    const container = mountElement(React.createElement(TopicReaderPane, { ...props, detail, onOpenInAppUrl }));
    act(() => container.querySelector<HTMLAnchorElement>('a[href$="example.zip"]')!.click());
    expect(onOpenInAppUrl.mock.calls).toEqual([["https://linux.do/uploads/short-url/example.zip"]]);
    expect(openUrlMock).not.toHaveBeenCalled();
  });

  it("shows the toolbar title only after the whole headline scrolls away and resets expansion on return", () => {
    vi.spyOn(HTMLHeadingElement.prototype, "getBoundingClientRect").mockReturnValue(new DOMRect(0, 14, 360, 66));
    const detail = makeDetail(makePost());
    const container = mountElement(React.createElement(TopicReaderPane, { ...readerProps(), detail }));
    const pane = container.querySelector<HTMLElement>(".lindo-reader-scroll")!;
    const toolbar = pane.querySelector("header")!;
    const scroll = (top: number) => act(() => {
      pane.scrollTop = top;
      pane.dispatchEvent(new Event("scroll"));
    });
    const title = () => toolbar.querySelector<HTMLButtonElement>("button[aria-expanded]");
    scroll(79);
    expect(toolbar.textContent).toBe("话题");
    scroll(80);
    expect(title()?.textContent).toBe(detail.title);
    act(() => title()!.click());
    expect(title()?.getAttribute("aria-expanded")).toBe("true");
    scroll(0);
    expect(toolbar.textContent).toBe("话题");
    scroll(100);
    expect(title()?.getAttribute("aria-expanded")).toBe("false");
  });

  it("opens the floor picker and the topic composer from independent floating controls", () => {
    const props = readerProps();
    const container = mountElement(React.createElement(TopicReaderPane, {
      ...props, detail: makeDetail(makePost()),
    }));
    const floors = container.querySelector<HTMLButtonElement>('button[title="楼层导航"]')!;
    const reply = container.querySelector<HTMLButtonElement>('button[aria-label="回复话题"]')!;
    expect(reply.textContent).toBe("");
    expect(floors.textContent).toContain("1 / 2 楼");
    act(() => floors.click());
    expect(floors.getAttribute("aria-expanded")).toBe("true");
    expect(container.querySelector('input[type="range"]')).not.toBeNull();
    act(() => { window.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape" })); });
    expect(container.querySelector('input[type="range"]')).toBeNull();
    expect(document.activeElement).toBe(floors);
    act(() => reply.click());
    expect(props.onOpenComposer).toHaveBeenCalledWith(expect.objectContaining({
      action: "REPLY", topicId: props.summary.id,
    }));
    expect(props.onOpenComposer.mock.calls[0][0].replyToPostNumber).toBeUndefined();
  });

  it("keeps the followed post number independent of the topic count", async () => {
    const posts = [
      { topic: { id: 42, posts_count: 3873 }, post_number: 28124 },
      { topic: { id: 43 }, post_number: 23689 },
    ];
    invokeMock.mockResolvedValue({ status: 200, body: JSON.stringify({ posts }) });
    const feed = await fetchTopicFeed({ sort: "follow", username: "reader" });
    expect(feed.topics.map(t => [t.postsCount, t.highestPostNumber])).toEqual([[3873, 28124], [2, 23689]]);
  });

  it("navigates sparse five-digit floors by post number after the target is rendered", async () => {
    const streamIds = Array.from({ length: 3873 }, (_, i) => 2001 + i);
    const detail = { ...makeDetail(makePost({ postNumber: 23689 })), postsCount: streamIds.length, streamIds };
    const props = readerProps();
    props.summary.highestPostNumber = 30001;
    const urls: URL[] = [];
    const scrolled: string[] = [];
    invokeMock.mockImplementation(async (cmd, args) => {
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      urls.push(url);
      const last = url.pathname.endsWith("/posts.json");
      if (last && !url.searchParams.getAll("post_ids[]").includes(String(streamIds.at(-1)))) {
        return { status: 200, body: JSON.stringify({ post_stream: { posts: [] } }) };
      }
      const post = last ? { id: streamIds.at(-1), post_number: 30000 } : { id: 5200, post_number: 28124 };
      return { status: 200, body: JSON.stringify({ id: 4242, post_stream: { stream: streamIds, posts: [
        { ...post, username: "user", cooked: "<p>远处的回复</p>" },
      ] } }) };
    });
    function Reader() {
      const [posts, setPosts] = React.useState(detail.posts);
      return React.createElement(TopicReaderPane, { ...props, isAuthorized: false, detail: { ...detail, posts },
        onAppendPosts: incoming => setPosts(prev => [...new Map([...prev, ...incoming].map(p => [p.id, p])).values()]) });
    }
    const previous = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = function () { scrolled.push(this.dataset.floor ?? ""); };
    try {
      const pane = mountElement(React.createElement(Reader));
      const open = () => act(() => pane.querySelector<HTMLButtonElement>('[title="楼层导航"]')!.click());
      async function enter(floor: number) {
        open();
        const input = pane.querySelector<HTMLInputElement>('[aria-label="楼层号"]')!;
        expect(pane.querySelector<HTMLInputElement>('[aria-label="选择楼层"]')!.max).toBe("30001");
        input.value = String(floor);
        const enterKey = new KeyboardEvent("keydown", { key: "Enter", bubbles: true, cancelable: true });
        await act(async () => { input.dispatchEvent(enterKey); });
        expect(enterKey.defaultPrevented).toBe(true);
      }
      expect(pane.textContent).toContain("3872 条回复");
      await enter(28124);
      expect(urls.some(u => u.pathname === "/t/4242/28124.json" && !u.search)).toBe(true);
      expect(scrolled.at(-1)).toBe("28124");
      const before = scrolled.length;
      await enter(28123);
      expect(pane.textContent).toContain("#28123 楼暂不可见");
      expect(scrolled).toHaveLength(before);
      open();
      const slider = pane.querySelector<HTMLInputElement>('[aria-label="选择楼层"]')!;
      slider.value = "28122";
      await act(async () => { slider.dispatchEvent(new Event("pointerup", { bubbles: true })); });
      expect(scrolled.at(-1)).toBe("28124");
      open();
      await act(async () => Array.from(pane.querySelectorAll("button")).find(b => b.textContent === "末楼")!.click());
      expect(scrolled.at(-1)).toBe("30000");
      expect(urls.some(u => u.searchParams.getAll("post_ids[]").includes(String(streamIds.at(-1))))).toBe(true);
      open();
      act(() => Array.from(pane.querySelectorAll("button")).find(b => b.textContent === "首楼")!.click());
      expect(scrolled.at(-1)).toBe("1");
    } finally {
      if (previous) HTMLElement.prototype.scrollIntoView = previous;
      else Reflect.deleteProperty(HTMLElement.prototype, "scrollIntoView");
    }
  });

  it("routes guests to login and keeps a closed topic read-only", () => {
    const props = readerProps();
    const detail = makeDetail(makePost());
    const guest = mountElement(React.createElement(TopicReaderPane, {
      ...props, detail, isAuthorized: false, currentUser: null,
    }));
    act(() => guest.querySelector<HTMLButtonElement>('button[aria-label="登录后回复话题"]')!.click());
    expect(props.onRequestGuestLogin).toHaveBeenCalledOnce();
    const closed = mountElement(React.createElement(TopicReaderPane, {
      ...props, detail: { ...detail, closed: true },
    }));
    const locked = closed.querySelector<HTMLButtonElement>('button[aria-label="话题已关闭回复"]')!;
    expect(locked.disabled).toBe(true);
    act(() => locked.click());
    expect(props.onOpenComposer).not.toHaveBeenCalled();
  });

  it("renders SideRail with quiet macOS hover pills, zero scale wobble, uniform label weight, and tabular-nums", () => {
    const container = mountElement(
      React.createElement(SideRail, {
        currentTab: "HOME",
        isDark: true,
        unreadCount: 12,
        isMacos: true,
        cfAttentionNeeded: true,
        onSelectTab: vi.fn(),
        onPublishClick: vi.fn(),
        onToggleTheme: vi.fn(),
        onTriggerVerify: vi.fn(),
      })
    );

    const rail = container.querySelector("aside");
    expect(rail?.className).toContain("select-none");

    const html = container.innerHTML;
    expect(html).not.toContain("scale-[");
    expect(html).not.toContain("scale-95");
    expect(html).not.toContain("transition-all");

    const interactivePills = container.querySelectorAll(".lindo-interactive");
    expect(interactivePills.length).toBeGreaterThanOrEqual(6);

    const badge = Array.from(container.querySelectorAll("span")).find(
      (el) => el.textContent === "12"
    );
    expect(badge?.className).toContain("tabular-nums");
  });

  it("enforces app.css native craft rules (.lindo-interactive, .lindo-tab-label, selectable content)", () => {
    const css = fs.readFileSync(path.join(SRC_ROOT, "styles/app.css"), "utf8");
    const homeFeed = fs.readFileSync(
      path.join(SRC_ROOT, "components/HomeFeedPane.tsx"),
      "utf8"
    );

    expect(css).toContain(
      "transition: background-color 120ms ease, color 120ms ease, border-color 120ms ease;"
    );
    expect(css).toContain(".lindo-tab-label::after");
    expect(css).toContain("content: attr(data-label);");
    expect(css).toContain(".lindo-feed-card[data-selected=\"false\"]:hover");
    expect(css).toContain(".lindo-cooked");
    expect(css).toContain("user-select: text;");

    expect(homeFeed).toContain("lindo-tab-label");
    expect(homeFeed).toContain("lindo-feed-card");
  });

  it("focuses the target post footer (reactions & boosts bar) when jumping from boost/like/reaction notifications", () => {
    // 1. Classification: boost (40/43/803), like (5/19), heart/reaction (25/39/900) focus footer; replies/badges do not
    expect(isReactionOrBoostNotification({ notificationType: 43 })).toBe(true);
    expect(isReactionOrBoostNotification({ notificationType: 40 })).toBe(true);
    expect(isReactionOrBoostNotification({ notificationType: 803 })).toBe(true);
    expect(isReactionOrBoostNotification({ notificationType: 5 })).toBe(true);
    expect(isReactionOrBoostNotification({ notificationType: 19 })).toBe(true);
    expect(isReactionOrBoostNotification({ notificationType: 25, reactionIcon: "heart" })).toBe(true);
    expect(isReactionOrBoostNotification({ notificationType: 25, reactionIcon: "+1" })).toBe(true);
    expect(isReactionOrBoostNotification({ notificationType: 2 })).toBe(false);
    expect(isReactionOrBoostNotification({ notificationType: 12, badgeId: 9 })).toBe(false);
    expect(isReactionOrBoostNotification({ notificationType: 5, isConsolidatedReplies: true })).toBe(false);

    // 2. Floor #1 with focusTargetFooter=true aligns [data-floor-actions="1"] (boosts + likes bar) into view
    const props = readerProps();
    const longOp = makePost({
      id: 901,
      postNumber: 1,
      cookedHtml: "<p>超长主贴正文</p>".repeat(30),
      likeCount: 12,
      boosts: [
        {
          id: 88,
          cooked: "<p>佬太强了</p>",
          username: "wangdachui2068",
          avatarTemplate: "",
        },
      ],
    });
    const detail = {
      ...makeDetail(longOp),
      posts: [longOp],
    };
    const scrolledCalls: Array<{ isFooter: boolean; block?: string }> = [];
    const previous = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = function (arg?: boolean | ScrollIntoViewOptions) {
      const block = typeof arg === "object" && arg ? arg.block : undefined;
      scrolledCalls.push({
        isFooter: this.getAttribute("data-floor-actions") === "1",
        block,
      });
    };
    try {
      mountElement(
        React.createElement(TopicReaderPane, {
          ...props,
          detail,
          targetFloor: 1,
          highlightTargetFloor: true,
          focusTargetFooter: true,
          targetJumpNonce: 1,
        })
      );
      expect(scrolledCalls.some((c) => c.isFooter && c.block === "end")).toBe(true);
    } finally {
      if (previous) HTMLElement.prototype.scrollIntoView = previous;
      else Reflect.deleteProperty(HTMLElement.prototype, "scrollIntoView");
    }
  });

  it("shows OP quick-edit main post shortcut from any floor (including deep floors without post #1 loaded) and hides it for non-OP readers", async () => {
    const props = readerProps();
    const deepReply = makePost({
      id: 5180,
      postNumber: 180,
      username: "bjt",
      canEdit: false,
      cookedHtml: "<p>第 180 楼反馈</p>",
    });
    const deepDetail = {
      ...makeDetail(deepReply),
      id: 4242,
      title: "开源推广 Lindo",
      opUsername: "jedilus",
      canEditTopic: true,
      postsCount: 188,
      streamIds: [5001, 5180],
      posts: [deepReply],
    };

    // 1. Non-OP reader must NOT see the OP quick-edit button
    const nonOpPane = mountElement(
      React.createElement(TopicReaderPane, {
        ...props,
        isAuthorized: true,
        currentUser: { userId: 99, username: "bjt", displayName: "bjt", avatarTemplate: "", trustLevel: 2 },
        detail: deepDetail,
      })
    );
    expect(nonOpPane.querySelector('button[aria-label="编辑主贴"]')).toBeNull();

    // 2. OP reading deep floor #180 sees "编辑主贴" and clicking fetches post #1 and launches EDIT composer
    invokeMock.mockImplementation(async (cmd: string, args: any) => {
      if (cmd === "site_request" && String(args?.url ?? "").includes("/t/4242")) {
        return {
          status: 200,
          isChallenge: false,
          isUnauthenticated: false,
          body: JSON.stringify({
            id: 4242,
            title: "开源推广 Lindo",
            category_id: 4,
            tags: ["lindo"],
            details: { created_by: { id: 88, username: "jedilus" }, can_edit: true },
            post_stream: {
              stream: [5001, 5180],
              posts: [
                {
                  id: 5001,
                  post_number: 1,
                  user_id: 88,
                  username: "jedilus",
                  cooked: "<p>主贴正文</p>",
                  can_edit: true,
                  yours: true,
                },
              ],
            },
          }),
        };
      }
      return { status: 200, isChallenge: false, isUnauthenticated: false, body: "{}" };
    });

    const onOpenComposer = vi.fn();
    const opPane = mountElement(
      React.createElement(TopicReaderPane, {
        ...props,
        isAuthorized: true,
        currentUser: { userId: 88, username: "jedilus", displayName: "Jedilus", avatarTemplate: "", trustLevel: 3 },
        detail: deepDetail,
        onOpenComposer,
      })
    );
    const editBtn = opPane.querySelector<HTMLButtonElement>('button[aria-label="编辑主贴"]');
    expect(editBtn).not.toBeNull();
    expect(editBtn!.textContent?.trim()).toBe("主贴");
    await act(async () => {
      editBtn!.click();
    });
    expect(onOpenComposer).toHaveBeenCalledWith(
      expect.objectContaining({
        action: "EDIT",
        topicId: 4242,
        postId: 5001,
        postNumber: 1,
        initialTitle: "开源推广 Lindo",
      })
    );
  });
});
