import { beforeEach, describe, expect, it, vi } from "vitest";
import type { NotificationItem } from "../lib/types";

const invokeMock = vi.fn();

vi.mock("@tauri-apps/api/core", () => ({
  invoke: (...args: any[]) => invokeMock(...args),
}));

vi.mock("@tauri-apps/api/window", () => ({
  getCurrentWindow: () => ({}),
}));

import {
  drainPendingMarkReads,
  fetchNotifications,
  fetchNotificationsPage,
  getForumBadges,
  getShortCachedUnreadCount,
  markAllNotificationsRead,
  markSingleNotificationRead,
  normalizeNotificationsLoadMoreUrl,
  recordConfirmedTopicFloorForNotifications,
  resetNotificationReadState,
  resolveAuthoritativeUnreadCount,
  saveCloudDraft,
  SiteError,
} from "../lib/api";

function makeNotif(id: number, overrides: Partial<NotificationItem> = {}): NotificationItem {
  return {
    id,
    notificationType: 2,
    read: false,
    createdAt: "2026-11-21T10:00:00Z",
    topicId: 100,
    postNumber: 2,
    title: `Topic ${id}`,
    actorUsername: "tester",
    ...overrides,
  };
}

function makeRawNotif(id: number, read = false, topicId = 100, postNumber = 2) {
  return {
    id,
    notification_type: 2,
    read,
    created_at: "2026-11-21T10:00:00Z",
    topic_id: topicId,
    post_number: postNumber,
    data: {
      topic_title: `Topic ${id}`,
      original_username: "tester",
    },
  };
}

describe("Notification read-state & 60-page sync refactor", () => {
  beforeEach(() => {
    invokeMock.mockReset();
    resetNotificationReadState();
  });

  it("resolves authoritative unread count across <60, mixed 60, and all-unread 60 pages", () => {
    const small = [makeNotif(1, { read: false }), makeNotif(2, { read: true })];
    expect(resolveAuthoritativeUnreadCount(small, 19, 60)).toBe(1);

    const fullMixed = Array.from({ length: 60 }, (_, idx) =>
      makeNotif(idx + 1, { read: idx >= 4 })
    );
    expect(resolveAuthoritativeUnreadCount(fullMixed, 50, 60)).toBe(4);

    const fullUnread = Array.from({ length: 60 }, (_, idx) =>
      makeNotif(idx + 1, { read: false })
    );
    expect(resolveAuthoritativeUnreadCount(fullUnread, 82, 60)).toBe(82);
  });

  it("optimistically marks single read in shortNotifCache, survives 403, and drains once recovered", async () => {
    let allowPut = false;
    let putCalls = 0;
    const serverNotifs = [makeRawNotif(11, false), makeRawNotif(12, false)];

    invokeMock.mockImplementation(async (cmd: string, args: any) => {
      if (cmd === "set_unread_badge") return null;
      if (cmd === "site_request" && args.url.includes("/notifications.json")) {
        return {
          status: 200,
          isChallenge: false,
          isUnauthenticated: false,
          body: JSON.stringify({ notifications: serverNotifs }),
        };
      }
      if (cmd === "site_request" && args.url.includes("/notifications/mark-read.json")) {
        putCalls += 1;
        if (!allowPut) {
          return {
            status: 403,
            isChallenge: true,
            isUnauthenticated: false,
            body: "<html>cf</html>",
          };
        }
        serverNotifs[0] = { ...serverNotifs[0], read: true };
        return {
          status: 200,
          isChallenge: false,
          isUnauthenticated: false,
          body: '{"success":"OK"}',
        };
      }
      return {};
    });

    const initial = await fetchNotifications(null, true);
    expect(initial.map((x) => x.read)).toEqual([false, false]);

    await markSingleNotificationRead(11);
    expect(putCalls).toBe(1);
    expect(getShortCachedUnreadCount()).toBe(1);

    // Opening Messages before the retry reads the optimistic cache, not a server acknowledgement.
    expect((await fetchNotifications())[0].read).toBe(true);
    allowPut = true;
    await drainPendingMarkReads();
    expect(serverNotifs[0].read).toBe(true);

    allowPut = false;
    serverNotifs[0].read = false;
    await markSingleNotificationRead(11);
    // Even if server hasn't persisted yet, forceRefresh still overlays locallyReadNotifIds
    // and drainPendingMarkReads keeps pending id until server 200
    const reloadedWhileBlocked = await fetchNotifications(null, true);
    expect(reloadedWhileBlocked.find((x) => x.id === 11)?.read).toBe(true);
    expect(reloadedWhileBlocked.find((x) => x.id === 12)?.read).toBe(false);

    allowPut = true;
    await drainPendingMarkReads();
    expect(putCalls).toBeGreaterThanOrEqual(2);
    expect(serverNotifs[0].read).toBe(true);
  });

  it("maps confirmed topic read floor to matching cached notifications and preserves across reload", async () => {
    const serverNotifs: any[] = [
      makeRawNotif(21, false, 500, 6),
      makeRawNotif(22, false, 500, 12),
      {
        ...makeRawNotif(23, false, 500, 2),
        notification_type: 5,
      },
      {
        ...makeRawNotif(24, false, 500, 3),
        notification_type: 2,
        data: {
          topic_title: "Topic 24",
          display_username: "3 条回复",
          consolidated_count: 3,
        },
      },
    ];

    invokeMock.mockImplementation(async (cmd: string, args: any) => {
      if (cmd === "set_unread_badge") return null;
      if (cmd === "site_request" && args.url.includes("/notifications.json")) {
        return {
          status: 200,
          isChallenge: false,
          isUnauthenticated: false,
          body: JSON.stringify({ notifications: serverNotifs }),
        };
      }
      if (cmd === "site_request" && args.url.includes("/notifications/mark-read.json")) {
        return {
          status: 200,
          isChallenge: false,
          isUnauthenticated: false,
          body: '{"success":"OK"}',
        };
      }
      return {};
    });

    await fetchNotifications(null, true);
    const cleared = recordConfirmedTopicFloorForNotifications(500, 8);
    expect(cleared).toBe(1);
    expect(getShortCachedUnreadCount()).toBe(3);

    const refreshed = await fetchNotifications(null, true);
    expect(refreshed.find((x) => x.id === 21)?.read).toBe(true);
    expect(refreshed.find((x) => x.id === 22)?.read).toBe(false);
    expect(refreshed.find((x) => x.id === 23)?.read).toBe(false);
    expect(refreshed.find((x) => x.id === 24)?.read).toBe(false);
  });

  it("clears locally tracked read notifications and topic floors on resetNotificationReadState", async () => {
    invokeMock.mockResolvedValue({
      status: 200,
      isChallenge: false,
      isUnauthenticated: false,
      body: JSON.stringify({ notifications: [makeRawNotif(31, false, 700, 3)] }),
    });

    await fetchNotifications(null, true);
    await markSingleNotificationRead(31);
    recordConfirmedTopicFloorForNotifications(700, 5);
    expect((await fetchNotifications(null, false))[0].read).toBe(true);

    resetNotificationReadState();
    const afterReset = await fetchNotifications(null, true);
    expect(afterReset[0].read).toBe(false);
  });

  it("counts older unread rows once and preserves their receipts across a head refresh", async () => {
    let fresh = [makeRawNotif(4, true), makeRawNotif(3)];
    const cursor = "/notifications.json?before_id=3";
    invokeMock.mockImplementation(async (cmd, args) => {
      if (cmd !== "site_request") return null;
      const body = args.method === "PUT" ? { success: "OK" }
        : args.url.includes("before_id") ? { notifications: [
            makeRawNotif(3), makeRawNotif(2), makeRawNotif(1), { ...makeRawNotif(6), notification_type: 6 },
          ] }
        : { notifications: fresh, load_more_notifications: cursor };
      return { status: 200, body: JSON.stringify(body) };
    });
    const head = await fetchNotificationsPage(null, true);
    const older = await fetchNotificationsPage(head.nextPageUrl, true);
    expect(getForumBadges()).toEqual({ notifications: 3, privateMessages: 1 });
    await markSingleNotificationRead(2, older.items.find(item => item.id === 2));
    expect(getForumBadges().notifications).toBe(2);
    fresh = [makeRawNotif(5), ...fresh];
    await fetchNotificationsPage(null, true);
    expect(getForumBadges().notifications).toBe(3);
    expect(getShortCachedUnreadCount()).toBe(3);
    await markAllNotificationsRead();
    await fetchNotificationsPage(cursor, true);
    expect(getForumBadges()).toEqual({ notifications: 0, privateMessages: 1 });
  });

  it("keeps an in-flight older page read when mark-all succeeds first", async () => {
    let release!: () => void;
    const blocked = new Promise<void>(resolve => { release = resolve; });
    invokeMock.mockImplementation(async (cmd, args) => {
      if (cmd !== "site_request") return null;
      if (args.method === "PUT") return { status: 200, body: '{"success":"OK"}' };
      const older = args.url.includes("before_id");
      if (older) await blocked;
      return { status: 200, body: JSON.stringify({
        notifications: [makeRawNotif(older ? 1 : 2)],
        load_more_notifications: older ? null : "/notifications.json?before_id=2",
      }) };
    });
    const head = await fetchNotificationsPage(null, true);
    const pending = fetchNotificationsPage(head.nextPageUrl, true);
    await markAllNotificationsRead();
    release();
    expect((await pending).items[0].read).toBe(true);
    expect(getForumBadges().notifications).toBe(0);
  });

  it("paginates notifications via Discourse cursor load_more_notifications without sending offset=", async () => {
    const requestedUrls: string[] = [];
    invokeMock.mockImplementation(async (cmd: string, args: any) => {
      if (cmd === "set_unread_badge") return null;
      if (cmd === "site_request") {
        const url = String(args?.url || "");
        requestedUrls.push(url);
        if (url === "https://linux.do/notifications.json?limit=60&silent=true") {
          return {
            status: 200,
            isChallenge: false,
            isUnauthenticated: false,
            body: JSON.stringify({
              notifications: [makeRawNotif(101, false)],
              load_more_notifications:
                "/notifications?before_created_at=2026-12-06T12%3A34%3A56.123456Z&before_id=101&limit=60&username=lucas",
            }),
          };
        }
        if (
          url ===
          "https://linux.do/notifications.json?before_created_at=2026-12-06T12%3A34%3A56.123456Z&before_id=101&limit=60&username=lucas"
        ) {
          return {
            status: 200,
            isChallenge: false,
            isUnauthenticated: false,
            body: JSON.stringify({
              notifications: [makeRawNotif(100, true)],
            }),
          };
        }
      }
      return { status: 400, isChallenge: false, isUnauthenticated: false, body: "{}" };
    });

    const page0 = await fetchNotificationsPage(null, true);
    expect(page0.items.map((x) => x.id)).toEqual([101]);
    expect(page0.nextPageUrl).toBe(
      "https://linux.do/notifications.json?before_created_at=2026-12-06T12%3A34%3A56.123456Z&before_id=101&limit=60&username=lucas"
    );

    // Cached page 0 hit preserves nextPageUrl without issuing a duplicate request
    const cachedPage0 = await fetchNotificationsPage(null, false);
    expect(cachedPage0.nextPageUrl).toBe(page0.nextPageUrl);
    expect(requestedUrls).toHaveLength(1);

    const page1 = await fetchNotificationsPage(page0.nextPageUrl, true);
    expect(page1.items.map((x) => x.id)).toEqual([100]);
    expect(page1.nextPageUrl).toBeNull();
    expect(requestedUrls.every((u) => !u.includes("offset="))).toBe(true);

    // URL normalization safety checks
    expect(normalizeNotificationsLoadMoreUrl("https://evil.com/notifications?before_id=1")).toBeNull();
    expect(normalizeNotificationsLoadMoreUrl("//evil.com/notifications?before_id=1")).toBeNull();
    expect(normalizeNotificationsLoadMoreUrl("/notifications/mark-read?id=1")).toBeNull();
    expect(normalizeNotificationsLoadMoreUrl("/notifications")).toBeNull();
    expect(
      normalizeNotificationsLoadMoreUrl(
        "HTTPS://LINUX.DO/notifications?before_created_at=2026-12-06T12%3A34%3A56.123456Z&before_id=101#frag"
      )
    ).toBe(
      "https://linux.do/notifications.json?before_created_at=2026-12-06T12%3A34%3A56.123456Z&before_id=101"
    );
  });

  it("discards permanent 4xx errors during drainPendingMarkReads so later notifications still drain", async () => {
    const putIds: string[] = [];
    let transientBlocked = true;
    invokeMock.mockImplementation(async (cmd: string, args: any) => {
      if (cmd === "set_unread_badge") return null;
      if (cmd === "site_request" && args.url.includes("/notifications/mark-read.json")) {
        const id = String(args?.form?.id || "");
        putIds.push(id);
        if (transientBlocked) {
          return { status: 403, isChallenge: true, isUnauthenticated: false, body: "<html>cf</html>" };
        }
        if (id === "51") {
          return { status: 404, isChallenge: false, isUnauthenticated: false, body: '{"errors":["not found"]}' };
        }
        return { status: 200, isChallenge: false, isUnauthenticated: false, body: '{"success":"OK"}' };
      }
      return {};
    });

    await markSingleNotificationRead(51);
    await markSingleNotificationRead(52);
    transientBlocked = false;
    putIds.length = 0;

    await drainPendingMarkReads();
    expect(putIds).toEqual(["51", "52"]);
    putIds.length = 0;

    // 51 was permanently discarded on 404 and 52 succeeded on 200, so a subsequent drain makes zero requests
    await drainPendingMarkReads();
    expect(putIds).toEqual([]);
  });

  it("never triggers interactive site_verify modal when background saveCloudDraft hits 403 challenge", async () => {
    const seenCmds: string[] = [];
    invokeMock.mockImplementation(async (cmd: string) => {
      seenCmds.push(cmd);
      if (cmd === "site_request") {
        return {
          status: 403,
          isChallenge: true,
          isUnauthenticated: false,
          body: "<!--lindo-cf-challenge--><html>Just a moment</html>",
          diag: { verifyAttempted: false, verifyCooldownMs: 0 },
        };
      }
      if (cmd === "site_verify") {
        return true;
      }
      return {};
    });

    await expect(
      saveCloudDraft({
        draftKey: "topic_100",
        sequence: 1,
        data: { reply: "typing draft..." },
      })
    ).rejects.toBeInstanceOf(SiteError);

    expect(seenCmds).toEqual(["site_request"]);
  });
});
