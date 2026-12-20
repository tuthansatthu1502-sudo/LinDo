import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import React, { act } from "react";
import { createRoot } from "react-dom/client";
import { expect, it, vi } from "vitest";
import { App } from "../App";

it("opens Connect directly in the site window from Profile and Discover", async () => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  const openSiteWindow = vi.fn();
  const requestReport = vi.fn();
  const openExternal = vi.fn();
  mockWindows("main");
  mockIPC((command, args) => {
    if (command === "bootstrap_state") {
      return { platform: "macos", isAuthorized: true, state: {
        currentUser: { username: "alice", displayName: "Alice", userId: 1, trustLevel: 3 },
      } };
    }
    if (command === "site_request") return { status: 200, body: "{}" };
    if (command === "open_in_app_forum_panel") openSiteWindow(args);
    if (command === "plugin:opener|open_url") openExternal();
    if (command === "fetch_connect_page_html") requestReport();
    return {};
  }, { shouldMockEvents: true });

  const container = document.body.appendChild(document.createElement("div"));
  const root = createRoot(container);
  const button = (label: string) => Array.from(container.querySelectorAll("button"))
    .find(node => node.textContent?.trim().startsWith(label));
  try {
    await act(async () => root.render(React.createElement(App)));
    for (const [tab, entry] of [["我的", "Connect"], ["发现", "Connect 中心"]]) {
      await act(async () => button(tab)!.click());
      if (tab === "我的") {
        expect(container.textContent).not.toContain("Connect 保级与成长");
      }
      const origin = button(entry)!;
      openSiteWindow.mockClear();
      await act(async () => origin.click());
      expect(openSiteWindow).toHaveBeenCalledTimes(1);
      expect(openSiteWindow).toHaveBeenCalledWith(expect.objectContaining({ url: "https://connect.linux.do/" }));
      expect(requestReport).not.toHaveBeenCalled();
      expect(button(entry)).toBe(origin);
    }
    openSiteWindow.mockImplementationOnce(() => { throw new Error("account changed"); });
    await act(async () => button("Connect 中心")!.click());
    expect(container.textContent).toContain("暂时无法打开 Connect");
    expect(openExternal).not.toHaveBeenCalled();
  } finally {
    await act(async () => root.unmount());
    container.remove();
    clearMocks();
    vi.unstubAllGlobals();
  }
});
