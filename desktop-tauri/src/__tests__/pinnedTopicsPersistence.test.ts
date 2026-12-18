// @vitest-environment jsdom
import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import { afterEach, describe, expect, it, vi } from "vitest";
import { App } from "../App";
import { SideRail } from "../components/SideRail";
import {
  MAX_PINNED_TOPICS,
  normalizePinnedTopicList,
  parsePinnedTopicInput,
} from "../lib/api";
import type { PinnedTopicRecord, UserPreferences } from "../lib/types";

(globalThis as any).IS_REACT_ACT_ENVIRONMENT = true;

const DEFAULT_PREFS: UserPreferences = {
  appearance: "dark",
  themeOption: "WARM_ORANGE",
  compactFeed: false,
  fontScale: 1,
  enableAnimations: true,
  splitFraction: 0.39,
  defaultSearchExpanded: false,
  echRoutingMode: "smart_auto",
};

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

function stubObservers(): void {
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
}

describe("Desktop built-in Pinned Topics persistence, SideRail popover, and App wiring", () => {
  afterEach(() => {
    unmountActive();
    clearMocks();
    localStorage.clear();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("normalizePinnedTopicList deduplicates, strips control chars, filters invalid IDs, and caps at 20", () => {
    const raw: PinnedTopicRecord[] = [
      { topicId: 0, title: "zero", pinnedAt: 1 },
      { topicId: -4, title: "neg", pinnedAt: 1 },
      {
        topicId: 3328943,
        title: "  \u0000Lindo\t\n主贴\x1b指南  ",
        slug: " lindo-main ",
        categoryName: " 开发\n调优 ",
        pinnedAt: -100,
      },
      { topicId: 3328943, title: "duplicate", pinnedAt: 999 },
      { topicId: 1002, title: "   \x07  ", pinnedAt: 500 },
    ];
    for (let id = 2000; id < 2030; id++) {
      raw.push({ topicId: id, title: `Topic ${id}`, pinnedAt: id });
    }
    const normalized = normalizePinnedTopicList(raw);
    expect(normalized).toHaveLength(MAX_PINNED_TOPICS);
    expect(normalized[0]).toEqual({
      topicId: 3328943,
      title: "Lindo 主贴指南",
      slug: "lindo-main",
      categoryName: "开发 调优",
      pinnedAt: 0,
    });
    expect(normalized[1].title).toBe("话题 #1002");
  });

  it("parsePinnedTopicInput accepts linux.do topic URLs and numeric IDs and rejects non-forum links", () => {
    expect(parsePinnedTopicInput("3328943")).toEqual({ topicId: 3328943 });
    expect(parsePinnedTopicInput("#3328943")).toEqual({ topicId: 3328943 });
    expect(parsePinnedTopicInput("https://linux.do/t/lindo-guide/3328943/12")).toEqual({
      topicId: 3328943,
      slug: "lindo-guide",
    });
    expect(parsePinnedTopicInput("/t/topic/9988")).toEqual({ topicId: 9988, slug: undefined });
    expect(parsePinnedTopicInput("https://evil.example/t/topic/3328943")).toBeNull();
    expect(parsePinnedTopicInput("0")).toBeNull();
    expect(parsePinnedTopicInput("-5")).toBeNull();
    expect(parsePinnedTopicInput("not-a-topic")).toBeNull();
  });

  it("SideRail renders built-in Pin button above theme toggle, opens left-list bottom half-screen drawer with rich avatar/title/category/tags cards, no paste-link UI, and supports reorder, unpin, and Escape/outside-click close", () => {
    const pinned: PinnedTopicRecord[] = [
      {
        topicId: 3328943,
        title: "Lindo 官方主贴",
        categoryName: "开发调优",
        categoryColorHex: "0088CC",
        tags: ["纯水", "人工智能"],
        authorUsername: "trader",
        authorAvatarTemplate: "/user_avatar/linux.do/trader/{size}/1.png",
        pinnedAt: 200,
      },
      {
        topicId: 888,
        title: "常看文档索引",
        categoryName: "文档共建",
        authorUsername: "neo",
        pinnedAt: 100,
      },
    ];
    const onOpenPinnedTopic = vi.fn();
    const onUnpinTopic = vi.fn();
    const onMovePinnedTopic = vi.fn();

    activeContainer = document.createElement("div");
    document.body.appendChild(activeContainer);
    activeRoot = createRoot(activeContainer);

    act(() => {
      activeRoot!.render(
        React.createElement(SideRail, {
          currentTab: "HOME",
          isDark: true,
          unreadCount: 0,
          isMacos: true,
          pinnedTopics: pinned,
          getPinnedDrawerAnchorRect: () => ({ left: 76, width: 412 }),
          onOpenPinnedTopic,
          onUnpinTopic,
          onMovePinnedTopic,
          onSelectTab: vi.fn(),
          onPublishClick: vi.fn(),
          onToggleTheme: vi.fn(),
        })
      );
    });

    const pinBtn = activeContainer.querySelector<HTMLButtonElement>('[data-testid="siderail-pinned-btn"]');
    const themeBtn = Array.from(activeContainer.querySelectorAll("button")).find((b) =>
      (b.getAttribute("title") || "").includes("外观")
    );
    expect(pinBtn).not.toBeNull();
    expect(themeBtn).toBeDefined();
    // Pin button sits right above theme toggle in DOM order
    const allButtons = Array.from(activeContainer.querySelectorAll("button"));
    expect(allButtons.indexOf(pinBtn!)).toBeLessThan(allButtons.indexOf(themeBtn!));
    expect(activeContainer.querySelector('[data-testid="siderail-pinned-count"]')?.textContent).toBe("2");

    // Open left-list bottom half-screen drawer (portaled to document.body)
    act(() => {
      pinBtn!.click();
    });
    const drawer = document.querySelector<HTMLElement>('[data-testid="siderail-pinned-popover"]');
    expect(drawer).not.toBeNull();
    // Drawer MUST NOT carry the 38px pill button class `lindo-reader-glass`!
    expect(drawer!.classList.contains("lindo-reader-glass")).toBe(false);
    expect(drawer!.getAttribute("data-drawer-mode")).toBe("left-half");
    expect(drawer!.style.left).toBe("76px");
    expect(drawer!.style.width).toBe("412px");
    expect(drawer!.style.height).toBe("52vh");
    expect(drawer!.textContent).toContain("固定帖子");
    expect(drawer!.textContent).toContain("2/20");
    expect(drawer!.textContent).toContain("Lindo 官方主贴");
    expect(drawer!.textContent).toContain("开发调优");
    expect(drawer!.textContent).toContain("纯水");
    expect(drawer!.textContent).toContain("人工智能");
    expect(drawer!.textContent).toContain("常看文档索引");
    // Paste-link UI MUST be removed
    expect(drawer!.querySelector('[data-testid="siderail-pinned-add-toggle"]')).toBeNull();
    expect(drawer!.querySelector('[data-testid="siderail-pinned-url-input"]')).toBeNull();
    expect(drawer!.textContent).not.toContain("粘贴链接");

    // Reorder down on first item & up on second item
    const moveDownFirst = drawer!.querySelector<HTMLButtonElement>('button[aria-label="下移 Lindo 官方主贴"]');
    const moveUpFirst = drawer!.querySelector<HTMLButtonElement>('button[aria-label="上移 Lindo 官方主贴"]');
    expect(moveUpFirst!.disabled).toBe(true);
    expect(moveDownFirst!.disabled).toBe(false);
    act(() => {
      moveDownFirst!.click();
    });
    expect(onMovePinnedTopic).toHaveBeenCalledWith(3328943, "down");

    // Unpin button does not open topic
    const unpinSecond = drawer!.querySelector<HTMLButtonElement>('button[aria-label="取消固定 常看文档索引"]');
    act(() => {
      unpinSecond!.click();
    });
    expect(onUnpinTopic).toHaveBeenCalledWith(888);
    expect(onOpenPinnedTopic).not.toHaveBeenCalled();

    // Click pinned item -> invokes onOpenPinnedTopic and closes drawer
    const firstItemBtn = drawer!.querySelector<HTMLButtonElement>(
      '[data-testid="siderail-pinned-item-3328943"] button'
    );
    act(() => {
      firstItemBtn!.click();
    });
    expect(onOpenPinnedTopic).toHaveBeenCalledWith(pinned[0]);
    expect(document.querySelector('[data-testid="siderail-pinned-popover"]')).toBeNull();

    // Reopen: Escape during IME composition must NOT close drawer, normal Escape closes it
    act(() => {
      pinBtn!.click();
    });
    expect(document.querySelector('[data-testid="siderail-pinned-popover"]')).not.toBeNull();
    act(() => {
      window.dispatchEvent(
        new KeyboardEvent("keydown", { key: "Escape", isComposing: true, bubbles: true })
      );
    });
    expect(document.querySelector('[data-testid="siderail-pinned-popover"]')).not.toBeNull();
    act(() => {
      window.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true }));
    });
    expect(document.querySelector('[data-testid="siderail-pinned-popover"]')).toBeNull();

    // Reopen and close via scrim/outside mousedown
    act(() => {
      pinBtn!.click();
    });
    expect(document.querySelector('[data-testid="siderail-pinned-popover"]')).not.toBeNull();
    act(() => {
      document.body.dispatchEvent(new MouseEvent("mousedown", { bubbles: true }));
    });
    expect(document.querySelector('[data-testid="siderail-pinned-popover"]')).toBeNull();

    // Empty state hint
    act(() => {
      activeRoot!.render(
        React.createElement(SideRail, {
          currentTab: "HOME",
          isDark: true,
          unreadCount: 0,
          isMacos: true,
          pinnedTopics: [],
          onSelectTab: vi.fn(),
          onPublishClick: vi.fn(),
          onToggleTheme: vi.fn(),
        })
      );
    });
    act(() => {
      activeContainer!.querySelector<HTMLButtonElement>('[data-testid="siderail-pinned-btn"]')!.click();
    });
    expect(document.querySelector('[data-testid="siderail-pinned-popover"]')?.textContent).toContain(
      "点击帖子右上角图钉即可固定常看话题"
    );
  });

  it("App hydrates pinnedTopics from bootstrap_state, persists local reorder/unpin via save_pinned_topics with zero network calls, and opens pinned topics cleanly", async () => {
    stubObservers();
    const ipcCalls: Array<{ cmd: string; args: any }> = [];
    mockWindows("main");
    mockIPC(
      (command, args: any) => {
        ipcCalls.push({ cmd: command, args });
        if (command === "bootstrap_state") {
          return {
            platform: "macos",
            isAuthorized: true,
            state: {
              currentUser: { username: "tester", userId: 7 },
              preferences: DEFAULT_PREFS,
              pinnedTopics: [
                {
                  topicId: 556677,
                  title: "陶哲轩说话靠谱么",
                  categoryName: "搞七捻三",
                  tags: ["纯水"],
                  authorUsername: "trader",
                  pinnedAt: 2000,
                },
                {
                  topicId: 3328943,
                  title: "Lindo 官方主贴",
                  categoryName: "开发调优",
                  tags: ["开源项目"],
                  authorUsername: "jedilus",
                  pinnedAt: 1000,
                },
              ],
            },
          };
        }
        if (command === "save_pinned_topics") {
          return args?.topics ?? [];
        }
        if (command === "site_request") {
          return { status: 200, body: JSON.stringify({ topic_list: { topics: [] } }) };
        }
        return {};
      },
      { shouldMockEvents: true }
    );

    activeContainer = document.createElement("div");
    document.body.appendChild(activeContainer);
    activeRoot = createRoot(activeContainer);

    await act(async () => {
      activeRoot!.render(React.createElement(App));
    });

    // Hydrated count = 2
    expect(activeContainer.querySelector('[data-testid="siderail-pinned-count"]')?.textContent).toBe("2");

    const siteReqCountBefore = ipcCalls.filter((c) => c.cmd === "site_request").length;

    // Open SideRail left-list half-screen pinned drawer
    await act(async () => {
      activeContainer!.querySelector<HTMLButtonElement>('[data-testid="siderail-pinned-btn"]')!.click();
    });
    const drawer = document.querySelector<HTMLElement>('[data-testid="siderail-pinned-popover"]')!;
    expect(drawer).not.toBeNull();
    expect(drawer.textContent).toContain("陶哲轩说话靠谱么");
    expect(drawer.textContent).toContain("纯水");

    // Move second item up -> order flips to [3328943, 556677] and persists with ZERO extra network calls
    await act(async () => {
      drawer
        .querySelector<HTMLButtonElement>('button[aria-label="上移 Lindo 官方主贴"]')!
        .click();
    });
    const afterReorder = ipcCalls.filter((c) => c.cmd === "save_pinned_topics").at(-1);
    expect(afterReorder!.args.topics.map((t: any) => t.topicId)).toEqual([3328943, 556677]);

    // Unpin 556677 -> persists [3328943]
    await act(async () => {
      drawer
        .querySelector<HTMLButtonElement>('button[aria-label="取消固定 陶哲轩说话靠谱么"]')!
        .click();
    });
    const afterUnpin = ipcCalls.filter((c) => c.cmd === "save_pinned_topics").at(-1);
    expect(afterUnpin!.args.topics.map((t: any) => t.topicId)).toEqual([3328943]);
    expect(ipcCalls.filter((c) => c.cmd === "site_request").length).toBe(siteReqCountBefore);
  });

  it("self-heals legacy unverified pinned topics corrupted by mid-thread commenter avatars back to details.created_by OP and never picks mid-thread posts[0]", async () => {
    stubObservers();
    const savedPayloads: PinnedTopicRecord[][] = [];
    const requestedHeaders: Array<{ url: string; headers?: Record<string, string> }> = [];
    mockWindows("main");
    mockIPC(
      (command, args: any) => {
        if (command === "bootstrap_state") {
          return {
            platform: "macos",
            isAuthorized: true,
            state: {
              currentUser: { username: "lucas", userId: 1 },
              preferences: DEFAULT_PREFS,
              pinnedTopics: [
                {
                  topicId: 990011,
                  title: "【开源推广 Lindo】Linux do 安卓端！PC 端！",
                  categoryName: "资源荟萃",
                  tags: ["开源推广", "LINUX-DO"],
                  // Previously corrupted by a mid-thread reply commenter:
                  authorUsername: "doraemon_replier",
                  authorAvatarTemplate: "/user_avatar/linux.do/doraemon_replier/{size}/99.png",
                  pinnedAt: 3000,
                },
              ],
            },
          };
        }
        if (command === "save_pinned_topics") {
          savedPayloads.push(args?.topics ?? []);
          return args?.topics ?? [];
        }
        if (command === "site_request") {
          const url = String(args?.url || "");
          requestedHeaders.push({ url, headers: args?.headers });
          if (url.includes("/t/990011.json")) {
            return {
              status: 200,
              body: JSON.stringify({
                id: 990011,
                title: "【开源推广 Lindo】Linux do 安卓端！PC 端！",
                category_id: 14,
                tags: ["开源推广", "LINUX-DO"],
                details: {
                  created_by: {
                    id: 1,
                    username: "jedilus",
                    name: "Lucas",
                    avatar_template: "/user_avatar/linux.do/jedilus/{size}/777.png",
                  },
                },
                // Even if post_stream only had mid-thread posts (no #1), created_by OP must win!
                post_stream: {
                  stream: [50480],
                  posts: [
                    {
                      id: 50480,
                      post_number: 480,
                      username: "doraemon_replier",
                      avatar_template: "/user_avatar/linux.do/doraemon_replier/{size}/99.png",
                      cooked: "<p>前排支持</p>",
                    },
                  ],
                },
              }),
            };
          }
          return { status: 200, body: JSON.stringify({ topic_list: { topics: [] } }) };
        }
        return {};
      },
      { shouldMockEvents: true }
    );

    activeContainer = document.createElement("div");
    document.body.appendChild(activeContainer);
    activeRoot = createRoot(activeContainer);

    await act(async () => {
      activeRoot!.render(React.createElement(App));
    });
    await act(async () => {
      await Promise.resolve();
      await Promise.resolve();
    });

    const healReq = requestedHeaders.find((r) => r.url.includes("/t/990011.json"));
    expect(healReq).toBeDefined();
    expect(healReq!.headers?.["Discourse-Background"]).toBe("true");
    expect(healReq!.url).not.toContain("track_visit=true");

    expect(savedPayloads.length).toBeGreaterThan(0);
    const latestSaved = savedPayloads.at(-1)!;
    expect(latestSaved[0]).toMatchObject({
      topicId: 990011,
      authorUsername: "jedilus",
      authorAvatarTemplate: "/user_avatar/linux.do/jedilus/{size}/777.png",
      opVerified: true,
    });
  });
});
