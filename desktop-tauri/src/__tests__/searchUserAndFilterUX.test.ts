import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, describe, expect, it, vi } from "vitest";
import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import {
  extractInlineUserSearchTerm,
  mergeSearchUserHits,
  searchCommunity,
} from "../lib/api";
import { GlobalSearchModal } from "../components/SecondaryScreens";
import { extractPastedLinuxDoTopicLink } from "../lib/cooked";
import { readRecentSearches } from "../lib/recentSearches";
import { clearSearchDirectLinkPreviewCacheForTest } from "../lib/searchDirectLinkPreview";

describe("P0-02 Global Search & User Search UX", () => {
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

  it("extractInlineUserSearchTerm and mergeSearchUserHits prioritize exact handle match and skip filtered queries", () => {
    expect(extractInlineUserSearchTerm("@wpd")).toBe("wpd");
    expect(extractInlineUserSearchTerm("＠Jedilus")).toBe("Jedilus");
    expect(extractInlineUserSearchTerm("wpd")).toBe("wpd");
    expect(extractInlineUserSearchTerm("猫")).toBe("猫");
    expect(extractInlineUserSearchTerm("a")).toBeNull();
    expect(extractInlineUserSearchTerm("docker compose guide")).toBeNull();
    expect(extractInlineUserSearchTerm("#develop")).toBeNull();
    expect(extractInlineUserSearchTerm("wpd", { inTitle: true })).toBeNull();

    const merged = mergeSearchUserHits(
      [
        { username: "wpd_helper", name: "Helper", avatarTemplate: "/a.png" },
        { username: "wpd", name: "WPD", avatarTemplate: "/wpd.png", trustLevel: 3 },
      ],
      [{ username: "WPD", name: "", avatarTemplate: "" }],
      "@wpd",
      6
    );
    expect(merged.map((u) => u.username)).toEqual(["wpd", "wpd_helper"]);
    expect(merged[0].trustLevel).toBe(3);
  });

  it("searchCommunity merges /u/search/users.json hits and gracefully degrades when user endpoint returns 429", async () => {
    mockWindows("main");
    let failUsers429 = false;
    const requestedPaths: string[] = [];
    mockIPC(async (cmd, args: any) => {
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      requestedPaths.push(url.pathname + url.search);
      if (url.pathname === "/u/search/users.json") {
        if (failUsers429) {
          return { status: 429, body: JSON.stringify({ errors: ["rate limited"] }) };
        }
        return {
          status: 200,
          body: JSON.stringify({
            users: [
              { username: "wpd", name: "WPD 佬友", avatar_template: "/u/wpd/{size}.png", trust_level: 3 },
            ],
          }),
        };
      }
      if (url.pathname === "/search.json") {
        return {
          status: 200,
          body: JSON.stringify({
            posts: [{ id: 11, topic_id: 201, post_number: 1, username: "wpd", blurb: "搜索功能优化建议" }],
            topics: [{ id: 201, title: "搜索体验反馈", posts_count: 5 }],
            users: [],
          }),
        };
      }
      return { status: 200, body: "{}" };
    });

    const first = await searchCommunity("@wpd", 1);
    expect(first.posts).toHaveLength(1);
    expect(first.users.map((u) => u.username)).toEqual(["wpd"]);
    expect(requestedPaths.some((p) => p.startsWith("/u/search/users.json?term=wpd"))).toBe(true);

    // 429 on user directory must NOT fail primary post search
    failUsers429 = true;
    const degraded = await searchCommunity("wpd", 1);
    expect(degraded.posts).toHaveLength(1);
    expect(degraded.users).toEqual([]);
  });

  it("GlobalSearchModal supports dedicated Users scope, inline user cards, author autocomplete, and auto-refresh on sort/filter", async () => {
    mockWindows("main");
    const searchQueries: string[] = [];
    const userQueries: string[] = [];
    mockIPC(async (cmd, args: any) => {
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      if (url.pathname === "/u/search/users.json") {
        userQueries.push(url.searchParams.get("term") || "");
        return {
          status: 200,
          body: JSON.stringify({
            users: [
              { username: "wpd", name: "WPD 佬友", avatar_template: "/u/wpd/{size}.png", trust_level: 3 },
              { username: "wpd_dev", name: "WPD Dev", avatar_template: "/u/wpd_dev/{size}.png", trust_level: 2 },
            ],
          }),
        };
      }
      if (url.pathname === "/search.json") {
        const q = url.searchParams.get("q") || "";
        searchQueries.push(q);
        return {
          status: 200,
          body: JSON.stringify({
            posts: [{ id: 21, topic_id: 301, post_number: 1, username: "wpd", blurb: `命中 ${q}` }],
            topics: [{ id: 301, title: `结果：${q}`, posts_count: 8 }],
            users: [],
          }),
        };
      }
      return { status: 200, body: "{}" };
    });

    const inspectedUsers: string[] = [];
    const container = mount(
      React.createElement(GlobalSearchModal, {
        categories: [{ id: 4, name: "开发调优", displayName: "开发调优", slug: "develop", colorHex: "2563EB", description: "", readRestricted: false }],
        onSelectHit: () => {},
        onInspectUser: (u) => inspectedUsers.push(u),
        onClose: () => {},
      })
    );

    const setInputValue = (el: HTMLInputElement, value: string) => {
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!;
      setter.call(el, value);
      el.dispatchEvent(new Event("input", { bubbles: true }));
    };

    const mainInput = container.querySelector<HTMLInputElement>('input[type="text"]')!;
    const submitBtn = () =>
      Array.from(container.querySelectorAll("button")).find((b) => b.textContent === "搜索")!;

    // 1. Search "@wpd" in All scope -> top inline user hit appears from /u/search/users.json
    await act(async () => {
      setInputValue(mainInput, "@wpd");
    });
    await act(async () => {
      submitBtn().click();
    });
    await act(async () => {
      await vi.waitFor(() => {
        expect(container.querySelector('[data-inline-user-hit="wpd"]')).toBeTruthy();
      });
    });

    // 2. Click sort ("最多获赞") -> auto-refreshes WITHOUT wiping to "点击搜索或按回车查看结果"
    const likesBtn = Array.from(container.querySelectorAll("button")).find(
      (b) => b.textContent === "最多获赞"
    )!;
    await act(async () => {
      likesBtn.click();
    });
    await act(async () => {
      await vi.waitFor(() => {
        expect(searchQueries.some((q) => q.includes("order:likes"))).toBe(true);
      });
    });
    expect(container.textContent).not.toContain("点击搜索或按回车查看结果");

    // 3. Switch to Users scope -> shows dedicated user cards with "看主页" and "看他的帖子"
    const usersTab = container.querySelector<HTMLButtonElement>('[data-search-scope="users"]')!;
    await act(async () => {
      usersTab.click();
    });
    await act(async () => {
      await vi.waitFor(() => {
        expect(container.querySelector('[data-user-search-card="wpd"]')).toBeTruthy();
      });
    });

    // Clicking "看主页" inspects user
    const profileBtn = container.querySelector<HTMLButtonElement>('[data-user-action-profile="wpd"]')!;
    await act(async () => {
      profileBtn.click();
    });
    expect(inspectedUsers).toEqual(["wpd"]);

    // Clicking "看他的帖子" switches back to All scope with author filter & queries @wpd posts
    const postsBtn = container.querySelector<HTMLButtonElement>('[data-user-action-posts="wpd"]')!;
    await act(async () => {
      postsBtn.click();
    });
    await act(async () => {
      await vi.waitFor(() => {
        expect(searchQueries[searchQueries.length - 1]).toContain("@wpd");
      });
    });

    // 4. Author autocomplete in Advanced Filters
    const authorInput = container.querySelector<HTMLInputElement>(
      'input[placeholder="限定作者（@用户名）"]'
    )!;
    expect(authorInput).toBeTruthy();
    await act(async () => {
      authorInput.focus();
      setInputValue(authorInput, "wpd_d");
      await new Promise((r) => setTimeout(r, 300));
    });
    await act(async () => {
      await vi.waitFor(() => {
        expect(container.querySelector('[data-author-suggestion="wpd_dev"]')).toBeTruthy();
      });
    });
    const suggestionBtn = container.querySelector<HTMLButtonElement>(
      '[data-author-suggestion="wpd_dev"]'
    )!;
    await act(async () => {
      suggestionBtn.dispatchEvent(new MouseEvent("mousedown", { bubbles: true }));
    });
    await act(async () => {
      await vi.waitFor(() => {
        expect(searchQueries[searchQueries.length - 1]).toContain("@wpd_dev");
      });
    });
    expect(userQueries.length).toBeGreaterThanOrEqual(2);
  });

  it("extractPastedLinuxDoTopicLink parses bare, scheme-less, #post_N, /last, /p/id, and mixed share text while rejecting non-topic links", () => {
    expect(extractPastedLinuxDoTopicLink("https://linux.do/t/topic/3328943")).toEqual({
      kind: "topic",
      topicId: 3328943,
      matchedUrl: "https://linux.do/t/topic/3328943",
    });
    expect(extractPastedLinuxDoTopicLink("linux.do/t/3328943/28?u=lucas")).toEqual({
      kind: "topic",
      topicId: 3328943,
      postNumber: 28,
      matchedUrl: "https://linux.do/t/3328943/28?u=lucas",
    });
    expect(extractPastedLinuxDoTopicLink("https://www.linux.do/t/阿里云抽奖/3328943#post_16")).toEqual({
      kind: "topic",
      topicId: 3328943,
      postNumber: 16,
      matchedUrl: "https://www.linux.do/t/%E9%98%BF%E9%87%8C%E4%BA%91%E6%8A%BD%E5%A5%96/3328943#post_16",
    });
    expect(extractPastedLinuxDoTopicLink("https://linux.do/t/topic/3328943/last")).toEqual({
      kind: "topic",
      topicId: 3328943,
      postNumber: 999_999,
      matchedUrl: "https://linux.do/t/topic/3328943/last",
    });
    expect(
      extractPastedLinuxDoTopicLink("【好帖推荐】快看 https://linux.do/t/topic/3328943/28?u=lucas，绝了！")
    ).toEqual({
      kind: "topic",
      topicId: 3328943,
      postNumber: 28,
      matchedUrl: "https://linux.do/t/topic/3328943/28?u=lucas",
    });
    expect(extractPastedLinuxDoTopicLink("[查看楼层](https://linux.do/p/987654)")).toEqual({
      kind: "post",
      postId: 987654,
      matchedUrl: "https://linux.do/p/987654",
    });

    expect(extractPastedLinuxDoTopicLink("linux.do 每日签到")).toBeNull();
    expect(extractPastedLinuxDoTopicLink("https://notlinux.do/t/topic/3328943")).toBeNull();
    expect(extractPastedLinuxDoTopicLink("https://connect.linux.do/t/topic/3328943")).toBeNull();
    expect(extractPastedLinuxDoTopicLink("https://linux.do/login")).toBeNull();
    expect(extractPastedLinuxDoTopicLink("https://linux.do/u/lucas")).toBeNull();
  });

  it("GlobalSearchModal recognizes pasted linux.do topic & /p/ links with instant Enter/click direct jump, 0 /search.json calls, and clean RecentSearches", async () => {
    mockWindows("main");
    const searchCalls: string[] = [];
    const postLookupCalls: string[] = [];
    mockIPC(async (cmd, args: any) => {
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      if (url.pathname === "/search.json") {
        searchCalls.push(url.href);
        return { status: 200, body: JSON.stringify({ posts: [], topics: [] }) };
      }
      if (url.pathname === "/posts/987654.json") {
        postLookupCalls.push(url.href);
        return {
          status: 200,
          body: JSON.stringify({ id: 987654, topic_id: 445566, post_number: 19 }),
        };
      }
      return { status: 200, body: "{}" };
    });

    const selected: Array<{ tid: number; floor?: number }> = [];
    let closedCount = 0;
    const owner = "test:direct-link-jump";
    const container = mount(
      React.createElement(GlobalSearchModal, {
        historyOwner: owner,
        onSelectHit: (tid, _title, floor) => selected.push({ tid, floor }),
        onClose: () => {
          closedCount += 1;
        },
      })
    );

    const setInputValue = (el: HTMLInputElement, value: string) => {
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!;
      setter.call(el, value);
      el.dispatchEvent(new Event("input", { bubbles: true }));
    };

    const mainInput = container.querySelector<HTMLInputElement>('input[type="text"]')!;

    // 1. Paste mixed WeChat share text with topic + floor -> direct-jump card renders immediately
    await act(async () => {
      setInputValue(mainInput, "【抽奖】看看 https://linux.do/t/topic/3328943/28?u=lucas 绝了！");
    });
    const directCard = container.querySelector<HTMLButtonElement>('[data-testid="search-direct-topic-link"]');
    expect(directCard).toBeTruthy();
    expect(directCard!.textContent).toContain("帖子 #3328943 · 第 28 楼");
    expect(directCard!.textContent).not.toContain("回车直达");

    // Press Enter -> opens topic #3328943 floor 28, closes modal, 0 /search.json, 0 RecentSearches pollution
    await act(async () => {
      mainInput.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
    });
    expect(selected).toEqual([{ tid: 3328943, floor: 28 }]);
    expect(closedCount).toBe(1);
    expect(searchCalls).toEqual([]);
    expect(readRecentSearches(owner)).toEqual([]);

    // 2. Paste short post permalink `/p/987654` and click direct-jump row -> resolves via /posts/987654.json
    await act(async () => {
      setInputValue(mainInput, "linux.do/p/987654");
    });
    const postCard = container.querySelector<HTMLButtonElement>('[data-testid="search-direct-topic-link"]')!;
    expect(postCard.textContent).toContain("楼层链接 #987654");
    await act(async () => {
      postCard.click();
    });
    await act(async () => {
      await vi.waitFor(() => {
        expect(selected).toEqual([
          { tid: 3328943, floor: 28 },
          { tid: 445566, floor: 19 },
        ]);
      });
    });
    expect(postLookupCalls).toHaveLength(1);
    expect(searchCalls).toEqual([]);
    expect(closedCount).toBe(2);
    expect(readRecentSearches(owner)).toEqual([]);
  });

  it("GlobalSearchModal renders a pasted topic link exactly like a normal search hit (avatar, author, title, excerpt) via a silent background lookup", async () => {
    mockWindows("main");
    clearSearchDirectLinkPreviewCacheForTest();
    const topicLookups: Array<{ url: string; background: boolean }> = [];
    mockIPC(async (cmd, args: any) => {
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      if (url.pathname === "/t/3379845.json") {
        topicLookups.push({ url: url.href, background: args.headers?.["Discourse-Background"] === "true" });
        return {
          status: 200,
          body: JSON.stringify({
            id: 3379845,
            title: "Lindo 鸿蒙端内测招募",
            posts_count: 42,
            details: { created_by: { username: "lucas", avatar_template: "/user_avatar/linux.do/lucas/{size}/1.png" } },
            post_stream: {
              posts: [
                {
                  id: 1,
                  post_number: 1,
                  username: "lucas",
                  avatar_template: "/user_avatar/linux.do/lucas/{size}/1.png",
                  cooked: "<p>欢迎大家参与<strong>内测</strong></p>",
                  created_at: new Date().toISOString(),
                  like_count: 7,
                },
              ],
            },
          }),
        };
      }
      return { status: 200, body: "{}" };
    });

    const container = mount(
      React.createElement(GlobalSearchModal, {
        historyOwner: "test:direct-link-preview",
        onSelectHit: () => {},
        onClose: () => {},
      })
    );
    const mainInput = container.querySelector<HTMLInputElement>('input[type="text"]')!;
    await act(async () => {
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!;
      setter.call(mainInput, "https://linux.do/t/topic/3379845");
      mainInput.dispatchEvent(new Event("input", { bubbles: true }));
    });
    // 260ms 去抖 + 后台读取完成后，React 在 act 结束时提交预览
    await act(async () => {
      await new Promise((r) => setTimeout(r, 600));
    });
    const card = container.querySelector('[data-testid="search-direct-topic-link"]')!;
    expect(card.textContent).toContain("Lindo 鸿蒙端内测招募");
    expect(card.textContent).toContain("欢迎大家参与 内测");
    expect(card.textContent).toContain("@lucas");
    expect(card.textContent).toContain("42 帖");
    expect(card.textContent).toContain("7 赞");
    expect(card.textContent).not.toContain("回车直达");
    expect(topicLookups).toHaveLength(1);
    expect(topicLookups[0].background).toBe(true);
  });
});
