import React, { act } from "react";
import { createRoot } from "react-dom/client";
import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import { expect, it, vi } from "vitest";
import { App } from "../App";
import { readRecentSearches, saveRecentSearches, withRecentSearch } from "../lib/recentSearches";

it("keeps the last 20 distinct terms per account across storage reads and deletion", () => {
  let terms: string[] = [];
  for (let i = 0; i < 25; i++) terms = withRecentSearch(terms, "Query" + i);
  terms = withRecentSearch(terms, " query15 ");
  expect(terms).toHaveLength(20);
  expect(terms.slice(0, 2)).toEqual(["query15", "Query24"]);
  expect(terms).not.toContain("Query15");
  saveRecentSearches("test-a", terms);
  expect(readRecentSearches("test-a")).toEqual(terms);
  expect(readRecentSearches("test-b")).toEqual([]);
  saveRecentSearches("test-a", []);
  expect(readRecentSearches("test-a")).toEqual([]);
});

it.each(["macos", "windows", "linux"])("reopens search from the keyboard and sidebar on %s, keeping pages and keywords", async platform => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  vi.stubGlobal("IntersectionObserver", class { observe() {} unobserve() {} disconnect() {} });
  mockWindows("main");
  const reads: string[] = [];
  mockIPC(async (cmd, args: any) => {
    if (cmd === "bootstrap_state") return { platform, isAuthorized: true,
      state: {currentUser: {userId: 22, username: "searchtester"}, preferences: {autoOpenFirstTopic:false}} };
    if (cmd !== "site_request") return {};
    const url = new URL(args.url);
    let data: unknown = {};
    if (url.pathname === "/search.json") {
      const page = Number(url.searchParams.get("page"));
      reads.push(url.search);
      const posts = [{id: 800 + page, topic_id: 400 + page, post_number: 1, username: "reader"}];
      if (page === 2) posts.push({id: 850, topic_id: 402, post_number: 8, username: "other"});
      data = {posts,
        topics: [{id: 400 + page, title: "命中第" + page + "页"}], grouped_search_result: {more_full_page_results:page === 1}};
    }
    return {status:200, body:JSON.stringify(data)};
  }, {shouldMockEvents:true});
  const host = document.body.appendChild(document.createElement("div"));
  let root = createRoot(host);
  const rail = (label: string) => Array.from(host.querySelectorAll<HTMLButtonElement>("aside button")).find(b => b.textContent === label)!;
  const dialog = () => host.querySelector<HTMLElement>('[role="dialog"][aria-label="全站搜索"]')!;
  const button = (label: string) => Array.from(dialog().querySelectorAll("button")).find(b => b.textContent?.includes(label))!;
  const click = async (node: HTMLElement) => { expect(node).toBeTruthy(); await act(async () => { node.click(); }); };
  const settle = async () => { await act(async () => { await new Promise(resolve => setTimeout(resolve, 30)); }); };
  try {
    await act(async () => root.render(React.createElement(App)));
    await click(rail("我的"));
    await click(rail("搜索"));
    const input = dialog().querySelector("input")!;
    const submit = () => click([...dialog().querySelectorAll("button")].find(b => b.textContent === "搜索")!);
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!;
    await act(async () => {
      setter.call(input, "Claude");
      input.dispatchEvent(new Event("input", {bubbles:true}));
      await new Promise(resolve => setTimeout(resolve, 400));
    });
    expect(reads).toEqual([]);
    expect(readRecentSearches("user:searchtester")).toEqual([]);
    await act(async () => {
      input.dispatchEvent(new KeyboardEvent("keydown", {key:"Enter", isComposing:true, bubbles:true}));
    });
    expect(reads).toEqual([]);
    await submit();
    await settle();
    expect(readRecentSearches("user:searchtester")).toEqual(["Claude"]);
    await click(button("加载更多搜索结果"));
    const list = dialog().querySelector<HTMLElement>(".lindo-scroll")!;
    const marker = '[title="已浏览"]';
    expect(dialog().querySelector(marker)).toBeNull();
    list.scrollTop = 57;
    await click(button("命中第2页"));
    expect(dialog().style.display).toBe("none");
    await act(async () => {
      window.dispatchEvent(new KeyboardEvent("keydown", {
        key: "k", metaKey: platform === "macos", ctrlKey: platform !== "macos", bubbles: true,
      }));
    });
    expect(dialog().style.display).not.toBe("none");
    expect(dialog().querySelector("input")?.value).toBe("Claude");
    expect(list.scrollTop).toBe(57);
    expect(button("命中第2页").querySelector(marker)).not.toBeNull();
    expect(button("#8 楼").querySelector(marker)).toBeNull();
    expect(button("命中第1页").querySelector(marker)).toBeNull();
    await click(button("命中第1页"));
    expect(reads).toHaveLength(2);
    await click(rail("搜索"));
    expect(dialog().querySelectorAll(marker)).toHaveLength(2);
    await click(button("最多浏览"));
    await act(async () => { await vi.waitFor(() => expect(reads).toHaveLength(3)); });
    expect(button("命中第1页").querySelector(marker)).not.toBeNull();
    await click(button("高级筛选"));
    await click(button("仅搜标题"));
    await act(async () => { await vi.waitFor(() => expect(reads).toHaveLength(4)); });
    expect(button("命中第1页").querySelector(marker)).toBeNull();
    // An explicit repeat refreshes even a warm first page. Reopening alone kept the two pages above.
    await submit();
    await act(async () => { await vi.waitFor(() => expect(reads).toHaveLength(5)); });
    expect(reads[4]).toBe(reads[3]);
    expect(readRecentSearches("user:searchtester")).toEqual(["Claude"]);
    await click(button("仅搜标题"));
    await settle();
    await click(dialog().querySelector('[aria-label="清空搜索词"]')!);
    await click(button("Claude"));
    await settle();
    expect(button("命中第1页").querySelector(marker)).toBeNull();
    await act(async () => root.unmount());
    root = createRoot(host);
    await act(async () => root.render(React.createElement(App)));
    await click(rail("搜索"));
    await click(dialog().querySelector('[aria-label="删除搜索记录：Claude"]')!);
    expect(readRecentSearches("user:searchtester")).toEqual([]);
    await click(button("Docker"));
    await settle();
    await click(dialog().querySelector('[aria-label="清空搜索词"]')!);
    await click(button("清空记录"));
    expect(readRecentSearches("user:searchtester")).toEqual([]);
  } finally {
    await act(async () => root.unmount());
    host.remove();
    saveRecentSearches("user:searchtester", []);
    clearMocks();
    vi.unstubAllGlobals();
  }
});
