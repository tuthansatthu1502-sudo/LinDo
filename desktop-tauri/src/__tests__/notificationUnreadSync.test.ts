import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, describe, expect, it, vi } from "vitest";
import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import {
  fetchNotificationsPage,
  parseSessionUnreadCount,
  refreshCurrentUserSession,
  resetNotificationReadState,
} from "../lib/api";
import {
  App,
  DESKTOP_UNREAD_BACKOFF_BASE_MS,
  DESKTOP_UNREAD_FOCUS_DELAY_MS,
  DESKTOP_UNREAD_FOCUS_MIN_INTERVAL_MS,
  DESKTOP_UNREAD_POLL_INTERVAL_MS,
} from "../App";
import { discourseMessageBus } from "../lib/messageBus";

describe("Foreground unread notification parsing and live badge sync", () => {
  let root: Root | null = null;
  let host: HTMLDivElement | null = null;

  afterEach(() => {
    vi.useRealTimers();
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

  it("parseSessionUnreadCount counts unread_high_priority_notifications and unread_private_messages even when unread_notifications is 0", () => {
    // High-priority reply arrived while low-priority unread_notifications stays 0 and all_unread_notifications_count is absent
    expect(
      parseSessionUnreadCount({
        unread_notifications: 0,
        unread_high_priority_notifications: 2,
      })
    ).toBe(2);

    // Combined regular + high-priority
    expect(
      parseSessionUnreadCount({
        unread_notifications: 1,
        unread_high_priority_notifications: 3,
      })
    ).toBe(4);

    // Private message unread
    expect(
      parseSessionUnreadCount({
        unread_notifications: 0,
        unread_high_priority_notifications: 0,
        unread_private_messages: 1,
      })
    ).toBe(1);

    // Authoritative all_unread_notifications_count takes max when higher
    expect(
      parseSessionUnreadCount({
        all_unread_notifications_count: 7,
        unread_notifications: 2,
        unread_high_priority_notifications: 1,
      })
    ).toBe(7);
  });

  it("refreshCurrentUserSession never lets a warm 0-unread shortNotifCache silence a newly arrived notification", async () => {
    mockWindows("main");
    let notifFetches = 0;
    let serverHighPriorityUnread = 0;
    mockIPC(async (cmd, args: any) => {
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      if (url.pathname === "/notifications.json") {
        notifFetches += 1;
        return {
          status: 200,
          body: JSON.stringify({
            notifications:
              serverHighPriorityUnread > 0
                ? [
                    {
                      id: 902,
                      notification_type: 2,
                      read: false,
                      created_at: "2026-12-11T02:20:00Z",
                      topic_id: 500,
                      post_number: 3,
                      data: { topic_title: "新回复通知", original_username: "cos0" },
                    },
                    {
                      id: 901,
                      notification_type: 2,
                      read: true,
                      created_at: "2026-12-11T01:00:00Z",
                      topic_id: 400,
                      post_number: 1,
                      data: { topic_title: "旧通知", original_username: "old" },
                    },
                  ]
                : [
                    {
                      id: 901,
                      notification_type: 2,
                      read: true,
                      created_at: "2026-12-11T01:00:00Z",
                      topic_id: 400,
                      post_number: 1,
                      data: { topic_title: "旧通知", original_username: "old" },
                    },
                  ],
          }),
        };
      }
      if (url.pathname === "/session/current.json") {
        return {
          status: 200,
          body: JSON.stringify({
            current_user: {
              id: 42,
              username: "jedilus",
              name: "Jedilus",
              avatar_template: "/u/jedilus/{size}.png",
              trust_level: 3,
              unread_notifications: 0,
              unread_high_priority_notifications: serverHighPriorityUnread,
            },
          }),
        };
      }
      return { status: 200, body: "{}" };
    });

    // Warm shortNotifCache with 0 unread
    const initialPage = await fetchNotificationsPage(null, true);
    expect(initialPage.items.filter((x) => !x.read)).toHaveLength(0);
    expect(notifFetches).toBe(1);

    // Server receives 1 new high-priority reply within the 12s cache TTL
    serverHighPriorityUnread = 1;
    const session = await refreshCurrentUserSession();
    expect(session.unread).toBe(1);

    // Because shortNotifCache was invalidated on unread increase, opening notifications fetches fresh data immediately
    const nextPage = await fetchNotificationsPage(null, false);
    expect(notifFetches).toBe(2);
    expect(nextPage.items[0].id).toBe(902);
    expect(nextPage.items[0].read).toBe(false);
  });

  it("App syncs high-priority unread badge on 90s cadence + 1.5s-deferred focus with 0 MessageBus probes, no tab-switch spam, and 429 backoff", async () => {
    vi.useFakeTimers();
    vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
    vi.stubGlobal("IntersectionObserver", class { observe() {} unobserve() {} disconnect() {} });
    mockWindows("main");

    expect(discourseMessageBus.topicFallbackNeeded).toBe(true);
    expect(DESKTOP_UNREAD_POLL_INTERVAL_MS).toBe(90_000);
    expect(DESKTOP_UNREAD_FOCUS_MIN_INTERVAL_MS).toBe(30_000);
    expect(DESKTOP_UNREAD_FOCUS_DELAY_MS).toBe(1_500);
    expect(DESKTOP_UNREAD_BACKOFF_BASE_MS).toBe(60_000);

    let sessionPollCount = 0;
    let messageBusHits = 0;
    let highPriorityUnread = 0;
    let nextSessionStatus = 200;
    let nextSessionRateLimitedMs: number | null = null;

    mockIPC(async (cmd, args: any) => {
      if (cmd === "bootstrap_state") {
        return {
          platform: "macos",
          isAuthorized: true,
          state: {
            currentUser: { userId: 42, username: "jedilus", displayName: "Jedilus", trustLevel: 3 },
            unreadNotifications: 0,
            preferences: { autoOpenFirstTopic: false },
          },
        };
      }
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      if (url.pathname === "/session/current.json") {
        sessionPollCount += 1;
        if (nextSessionStatus !== 200) {
          return {
            status: nextSessionStatus,
            rateLimitedMs: nextSessionRateLimitedMs,
            body: JSON.stringify({ errors: ["rate limited"] }),
          };
        }
        return {
          status: 200,
          body: JSON.stringify({
            current_user: {
              id: 42,
              username: "jedilus",
              name: "Jedilus",
              avatar_template: "/u/jedilus/{size}.png",
              trust_level: 3,
              unread_notifications: 0,
              unread_high_priority_notifications: highPriorityUnread,
            },
          }),
        };
      }
      if (url.pathname.includes("/message-bus/")) {
        messageBusHits += 1;
        return { status: 404, body: "Not Found" };
      }
      if (url.pathname === "/latest.json" || url.pathname === "/top.json") {
        return { status: 200, body: JSON.stringify({ users: [], topic_list: { topics: [] } }) };
      }
      return { status: 200, body: "{}" };
    }, { shouldMockEvents: true });

    host = document.body.appendChild(document.createElement("div"));
    root = createRoot(host);

    await act(async () => {
      root!.render(React.createElement(App));
      await vi.advanceTimersByTimeAsync(5_000);
    });
    expect(sessionPollCount).toBe(1);
    // Cold-start must NOT fire even a single wasted /message-bus/ 404 probe (parity with Android 09df02c)
    expect(messageBusHits).toBe(0);

    // Switch away from HOME to DISCOVER tab — switching tabs must NOT fire a redundant session poll!
    const discoverBtn = Array.from(host.querySelectorAll<HTMLButtonElement>("aside button")).find(
      (b) => b.textContent?.includes("发现")
    )!;
    expect(discoverBtn).toBeTruthy();
    await act(async () => {
      discoverBtn.click();
      await vi.advanceTimersByTimeAsync(1_000);
    });
    expect(sessionPollCount).toBe(1);

    // Simulate a new high-priority reply arriving on server
    highPriorityUnread = 1;

    // 1. Advancing the calm 90s foreground interval refreshes unread badge even on DISCOVER tab
    await act(async () => {
      await vi.advanceTimersByTimeAsync(90_100);
    });
    expect(sessionPollCount).toBe(2);
    const messagesRailBtn = Array.from(host.querySelectorAll<HTMLButtonElement>("aside button")).find(
      (b) => b.textContent?.includes("消息")
    )!;
    expect(messagesRailBtn.textContent).toContain("1");

    // 2. Focus within 30s dedupe window does NOT fire another session poll
    highPriorityUnread = 3;
    await act(async () => {
      await vi.advanceTimersByTimeAsync(15_000);
      window.dispatchEvent(new Event("focus"));
      await vi.advanceTimersByTimeAsync(2_000);
    });
    expect(sessionPollCount).toBe(2);

    // 3. Focus after >= 30s waits 1.5s to avoid foreground burst, then updates badge to 3
    await act(async () => {
      await vi.advanceTimersByTimeAsync(15_000);
      window.dispatchEvent(new Event("focus"));
      await vi.advanceTimersByTimeAsync(500);
    });
    expect(sessionPollCount).toBe(2); // still waiting 1.5s focus delay
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1_200);
    });
    expect(sessionPollCount).toBe(3);
    expect(messagesRailBtn.textContent).toContain("3");

    // 4. HTTP 429 triggers exponential/Retry-After backoff (>= 75s) so subsequent focus does NOT pile on
    nextSessionStatus = 429;
    nextSessionRateLimitedMs = 75_000;
    await act(async () => {
      await vi.advanceTimersByTimeAsync(31_000);
      window.dispatchEvent(new Event("focus"));
      await vi.advanceTimersByTimeAsync(2_000);
    });
    expect(sessionPollCount).toBe(4); // hit 429

    // 40s later (> 30s focus dedupe, < 75s backoff) -> must remain silenced!
    nextSessionStatus = 200;
    nextSessionRateLimitedMs = null;
    await act(async () => {
      await vi.advanceTimersByTimeAsync(40_000);
      window.dispatchEvent(new Event("focus"));
      await vi.advanceTimersByTimeAsync(2_000);
    });
    expect(sessionPollCount).toBe(4);
    expect(messageBusHits).toBe(0);
  });

  it("holds back cold-start /session/current.json and /site.json while primary feed is blocked by challenge", async () => {
    vi.useFakeTimers();
    mockWindows("main");
    let feedChallenged = true;
    let sessionHits = 0;
    let siteHits = 0;

    mockIPC(async (cmd, args: any) => {
      if (cmd === "bootstrap_state") {
        return {
          platform: "macos",
          isAuthorized: true,
          state: {
            currentUser: { userId: 42, username: "jedilus", displayName: "Jedilus", trustLevel: 3 },
            unreadNotifications: 0,
            preferences: { autoOpenFirstTopic: false },
          },
        };
      }
      if (cmd !== "site_request") return {};
      const url = new URL(args.url);
      if (url.pathname === "/session/current.json") {
        sessionHits += 1;
        return {
          status: 200,
          body: JSON.stringify({
            current_user: {
              id: 42,
              username: "jedilus",
              name: "Jedilus",
              avatar_template: "/u/jedilus/{size}.png",
              trust_level: 3,
              unread_notifications: 0,
              unread_high_priority_notifications: 0,
            },
          }),
        };
      }
      if (url.pathname === "/site.json") {
        siteHits += 1;
        return { status: 200, body: JSON.stringify({ categories: [] }) };
      }
      if (url.pathname === "/latest.json" || url.pathname === "/top.json") {
        if (feedChallenged) {
          return {
            status: 403,
            isChallenge: true,
            body: "<!--lindo-cf-challenge--><html><title>Just a moment...</title></html>",
          };
        }
        return { status: 200, body: JSON.stringify({ users: [], topic_list: { topics: [] } }) };
      }
      return { status: 200, body: "{}" };
    }, { shouldMockEvents: true });

    host = document.body.appendChild(document.createElement("div"));
    root = createRoot(host);

    await act(async () => {
      root!.render(React.createElement(App));
      await vi.advanceTimersByTimeAsync(3_000);
    });
    expect(sessionHits).toBe(0);
    expect(siteHits).toBe(0);

    // Once primary feed recovers, homeReady flips true and both deferred calls proceed calmly
    feedChallenged = false;
    const retryBtn = Array.from(host.querySelectorAll<HTMLButtonElement>("button")).find(
      (b) => b.textContent?.includes("完成验证") || b.textContent?.includes("重试")
    );
    if (retryBtn) {
      await act(async () => {
        retryBtn.click();
        await vi.advanceTimersByTimeAsync(1_500);
      });
    }
  });
});
