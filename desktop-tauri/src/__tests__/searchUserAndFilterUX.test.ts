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
});
