import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, describe, expect, it, vi } from "vitest";
import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import {
  FLOATING_REFRESH_DEFAULT_Y_RATIO,
  FloatingRefreshButton,
  clampFloatingRefreshYRatio,
  resolveFloatingRefreshPosition,
  snapFloatingRefreshDrag,
} from "../components/FloatingRefreshButton";
import { App } from "../App";
import { resetNotificationReadState } from "../lib/api";

describe("FloatingRefreshButton geometry, dragging, and 佬友定制 integration", () => {
  let root: Root | null = null;
  let host: HTMLDivElement | null = null;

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
    resetNotificationReadState();
    clearMocks();
    vi.unstubAllGlobals();
  });

  it("clamps yRatio, resolves safe resting coordinates, and snaps drag to nearest edge", () => {
    expect(clampFloatingRefreshYRatio(Number.NaN)).toBe(FLOATING_REFRESH_DEFAULT_Y_RATIO);
    expect(clampFloatingRefreshYRatio(-0.5)).toBe(0.08);
    expect(clampFloatingRefreshYRatio(1.4)).toBe(0.92);
    expect(clampFloatingRefreshYRatio(0.45)).toBe(0.45);

    const rightPos = resolveFloatingRefreshPosition({
      containerWidth: 1000,
      containerHeight: 800,
      edge: "right",
      yRatio: 0.82,
    });
    expect(rightPos.left).toBe(1000 - 18 - 40);
    expect(rightPos.top).toBeGreaterThanOrEqual(64);
    expect(rightPos.top).toBeLessThanOrEqual(800 - 68 - 40);

    const leftPos = resolveFloatingRefreshPosition({
      containerWidth: 1000,
      containerHeight: 800,
      edge: "left",
      yRatio: 0.2,
    });
    expect(leftPos.left).toBe(18);

    const snapLeft = snapFloatingRefreshDrag({
      left: 120,
      top: 260,
      containerWidth: 1000,
      containerHeight: 800,
    });
    expect(snapLeft.edge).toBe("left");
    expect(snapLeft.yRatio).toBeGreaterThan(0.2);
    expect(snapLeft.yRatio).toBeLessThan(0.5);

    const snapRight = snapFloatingRefreshDrag({
      left: 780,
      top: 900,
      containerWidth: 1000,
      containerHeight: 800,
    });
    expect(snapRight.edge).toBe("right");
    expect(snapRight.yRatio).toBe(0.92);
  });

  it("distinguishes stationary click from drag-and-snap without misfiring refresh", () => {
    vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
    host = document.body.appendChild(document.createElement("div"));
    const container = document.createElement("div");
    container.getBoundingClientRect = () =>
      ({
        left: 0,
        top: 0,
        right: 1000,
        bottom: 800,
        width: 1000,
        height: 800,
        x: 0,
        y: 0,
        toJSON: () => {},
      }) as DOMRect;
    host.appendChild(container);

    const onRefresh = vi.fn();
    const onPositionChange = vi.fn();
    const containerRef = { current: container };

    root = createRoot(container);
    act(() => {
      root!.render(
        React.createElement(FloatingRefreshButton, {
          containerRef,
          edge: "right",
          yRatio: 0.82,
          refreshing: false,
          onRefresh,
          onPositionChange,
        })
      );
    });

    const btn = container.querySelector<HTMLButtonElement>('[data-floating-refresh="true"]')!;
    expect(btn).toBeTruthy();
    expect(btn.dataset.edge).toBe("right");

    // 1. Plain click fires onRefresh
    act(() => {
      btn.click();
    });
    expect(onRefresh).toHaveBeenCalledTimes(1);
    expect(onPositionChange).not.toHaveBeenCalled();

    // 2. Drag across to left half snaps to left edge and suppresses click
    const mkPointer = (type: string, clientX: number, clientY: number) =>
      new MouseEvent(type, { bubbles: true, cancelable: true, clientX, clientY }) as unknown as PointerEvent;
    Object.defineProperty(MouseEvent.prototype, "pointerId", { value: 1, configurable: true });
    Object.defineProperty(MouseEvent.prototype, "pointerType", { value: "mouse", configurable: true });

    act(() => {
      btn.dispatchEvent(mkPointer("pointerdown", 950, 600));
      window.dispatchEvent(mkPointer("pointermove", 120, 260));
      window.dispatchEvent(mkPointer("pointerup", 120, 260));
      btn.click();
    });
    expect(onPositionChange).toHaveBeenCalledTimes(1);
    expect(onPositionChange.mock.calls[0][0]).toBe("left");
    expect(onRefresh).toHaveBeenCalledTimes(1); // drag release must NOT trigger refresh!
  });

  it("defaults off in App, enables via 佬友定制, routes refresh by tab, and hides over Profile and Search modal", async () => {
    vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
    vi.stubGlobal("IntersectionObserver", class { observe() {} unobserve() {} disconnect() {} });
    mockWindows("main");

    let latestFetches = 0;
    let topFetches = 0;
    const savedPrefsLog: any[] = [];

    mockIPC(async (cmd, args: any) => {
      if (cmd === "bootstrap_state") {
        return {
          platform: "macos",
          isAuthorized: true,
          state: {
            currentUser: { userId: 42, username: "jedilus", displayName: "Jedilus", trustLevel: 3 },
            preferences: { autoOpenFirstTopic: false, floatingRefreshButton: false },
          },
        };
      }
      if (cmd === "save_preferences") {
        savedPrefsLog.push(args?.preferences);
        return {};
      }
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      if (url.pathname === "/latest.json") {
        latestFetches += 1;
        return { status: 200, body: JSON.stringify({ users: [], topic_list: { topics: [] } }) };
      }
      if (url.pathname === "/top.json") {
        topFetches += 1;
        return { status: 200, body: JSON.stringify({ users: [], topic_list: { topics: [] } }) };
      }
      if (url.pathname === "/session/current.json") {
        return {
          status: 200,
          body: JSON.stringify({
            current_user: { id: 42, username: "jedilus", name: "Jedilus", trust_level: 3 },
          }),
        };
      }
      return { status: 200, body: "{}" };
    }, { shouldMockEvents: true });

    host = document.body.appendChild(document.createElement("div"));
    root = createRoot(host);

    await act(async () => {
      root!.render(React.createElement(App));
      await new Promise((r) => setTimeout(r, 80));
    });

    // Default OFF: floating refresh button must NOT render
    expect(host.querySelector('[data-floating-refresh="true"]')).toBeNull();

    // Open 我的 -> 佬友定制 and enable 悬浮刷新按钮
    const findRailBtn = (label: string) =>
      Array.from(host!.querySelectorAll<HTMLButtonElement>("aside button")).find((b) =>
        b.textContent?.includes(label)
      )!;

    await act(async () => {
      findRailBtn("我的").click();
      await new Promise((r) => setTimeout(r, 40));
    });

    const customToggle = Array.from(host.querySelectorAll<HTMLButtonElement>("button")).find((b) =>
      b.textContent?.includes("佬友定制")
    )!;
    expect(customToggle).toBeTruthy();
    await act(async () => {
      customToggle.click();
      await new Promise((r) => setTimeout(r, 40));
    });

    const floatingSwitch = host.querySelector<HTMLButtonElement>('button[role="switch"][aria-label="悬浮刷新按钮"]')
      ?? Array.from(host.querySelectorAll<HTMLButtonElement>('button[role="switch"]')).find((btn) =>
        btn.parentElement?.textContent?.includes("悬浮刷新按钮")
      )!;
    expect(floatingSwitch).toBeTruthy();
    expect(floatingSwitch.getAttribute("aria-checked")).toBe("false");

    await act(async () => {
      floatingSwitch.click();
      await new Promise((r) => setTimeout(r, 40));
    });
    expect(savedPrefsLog.some((p) => p?.floatingRefreshButton === true)).toBe(true);
    // Still hidden while on 我的 (PROFILE) tab
    expect(host.querySelector('[data-floating-refresh="true"]')).toBeNull();

    // Switch back to 首页 -> floating refresh glass button appears and refreshes feed
    await act(async () => {
      findRailBtn("首页").click();
      await new Promise((r) => setTimeout(r, 40));
    });
    const floatingBtn = host.querySelector<HTMLButtonElement>('[data-floating-refresh="true"]')!;
    expect(floatingBtn).toBeTruthy();
    expect(floatingBtn.getAttribute("aria-label")).toBe("刷新首页列表");

    const latestBefore = latestFetches;
    await act(async () => {
      floatingBtn.click();
      await new Promise((r) => setTimeout(r, 60));
    });
    expect(latestFetches).toBeGreaterThan(latestBefore);

    // Switch to 发现 -> label updates and click refreshes /top.json
    await act(async () => {
      findRailBtn("发现").click();
      await new Promise((r) => setTimeout(r, 60));
    });
    const discoverFloatingBtn = host.querySelector<HTMLButtonElement>('[data-floating-refresh="true"]')!;
    expect(discoverFloatingBtn).toBeTruthy();
    expect(discoverFloatingBtn.getAttribute("aria-label")).toBe("刷新热门话题");
    const topBefore = topFetches;
    await act(async () => {
      discoverFloatingBtn.click();
      await new Promise((r) => setTimeout(r, 60));
    });
    expect(topFetches).toBeGreaterThan(topBefore);

    // Opening Global Search modal hides the floating refresh button
    await act(async () => {
      findRailBtn("搜索").click();
      await new Promise((r) => setTimeout(r, 40));
    });
    expect(host.querySelector('[data-floating-refresh="true"]')).toBeNull();
  });
});
