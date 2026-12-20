/**
 * @vitest-environment jsdom
 */
import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { NotificationItem } from "../lib/types";

const invokeMock = vi.hoisted(() => vi.fn());
vi.mock("@tauri-apps/api/core", () => ({ invoke: invokeMock }));
vi.mock("@tauri-apps/api/event", () => ({
  listen: vi.fn(async () => () => {}),
  emit: vi.fn(async () => {}),
}));
vi.mock("@tauri-apps/api/webview", () => ({
  getCurrentWebview: () => ({
    onDragDropEvent: vi.fn(async () => () => {}),
  }),
}));
vi.mock("@tauri-apps/api/window", () => ({
  getCurrentWindow: () => ({
    startDragging: vi.fn(),
    isMaximized: vi.fn(async () => false),
    minimize: vi.fn(),
    toggleMaximize: vi.fn(),
    close: vi.fn(),
    onResized: vi.fn(async () => () => {}),
  }),
}));
vi.mock("@tauri-apps/plugin-opener", () => ({ openUrl: vi.fn() }));

import {
  fetchNotificationsPage,
  formatNotificationGroupSummary,
  resetNotificationReadState,
  translateNotificationCustomMessage,
} from "../lib/api";
import { LinDoIcons } from "../components/LinDoIcons";
import {
  MessagesView,
  notificationFallbackVerb,
  notificationInlineActionLabel,
  resolveNotificationCornerIcon,
} from "../components/SecondaryScreens";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

const mounted: Array<{ root: Root; el: HTMLDivElement }> = [];

function mountEl(node: React.ReactElement): HTMLDivElement {
  const el = document.createElement("div");
  document.body.appendChild(el);
  const root = createRoot(el);
  act(() => {
    root.render(node);
  });
  mounted.push({ root, el });
  return el;
}

beforeEach(() => {
  invokeMock.mockReset();
  resetNotificationReadState();
});

afterEach(() => {
  while (mounted.length > 0) {
    const { root, el } = mounted.pop()!;
    act(() => root.unmount());
    el.remove();
  }
});

describe("Notification semantics, full Discourse enum coverage, and inline action tags (#197)", () => {
  it("parses 800 following with empty title (never '社区通知'), translates custom i18n keys, and formats group membership notifications", async () => {
    expect(translateNotificationCustomMessage("solved.accepted_notification")).toBe(
      "采纳了你的回答为解决方案"
    );
    expect(translateNotificationCustomMessage("discourse_assign.assign_notification")).toBe(
      "指派了话题给你"
    );
    expect(translateNotificationCustomMessage("some_plugin.unknown_internal_key")).toBe("");
    expect(translateNotificationCustomMessage("自定义中文消息")).toBe("自定义中文消息");

    expect(formatNotificationGroupSummary(22, "trust_level_3")).toBe(
      "已通过加入群组「trust_level_3」的申请"
    );
    expect(formatNotificationGroupSummary(23, "moderators", 3)).toBe(
      "收到 3 条加入群组「moderators」的申请"
    );
    expect(formatNotificationGroupSummary(15, "devs")).toBe("提及了群组 @devs");
    expect(formatNotificationGroupSummary(16, "vip", 5)).toBe("群组「vip」有 5 条新消息");

    invokeMock.mockImplementation(async (cmd, args) => {
      if (cmd === "site_request" && String(args?.url).includes("/notifications.json")) {
        return {
          status: 200,
          body: JSON.stringify({
            notifications: [
              {
                id: 7001,
                notification_type: 800,
                read: false,
                created_at: "2026-12-11T10:00:00Z",
                data: {
                  display_username: "wenjuhe",
                },
              },
              {
                id: 7002,
                notification_type: 14,
                read: false,
                topic_id: 5001,
                post_number: 3,
                fancy_title: "Tauri 打包问题请教",
                created_at: "2026-12-11T09:50:00Z",
                data: {
                  display_username: "op_author",
                  message: "solved.accepted_notification",
                },
              },
              {
                id: 7003,
                notification_type: 22,
                read: true,
                created_at: "2026-12-11T09:40:00Z",
                data: {
                  group_name: "trust_level_3",
                },
              },
              {
                id: 7004,
                notification_type: 14,
                read: true,
                created_at: "2026-12-11T09:30:00Z",
                data: {
                  display_username: "bot_user",
                  message: "obscure_plugin.raw_english_key",
                },
              },
            ],
          }),
        };
      }
      return { status: 200, body: "{}" };
    });

    const page = await fetchNotificationsPage(null, true);
    expect(page.items).toHaveLength(4);

    // 1. 800 following: title MUST be "" (NOT "社区通知")
    expect(page.items[0].title).toBe("");
    expect(page.items[0].actorUsername).toBe("wenjuhe");
    expect(notificationFallbackVerb(page.items[0])).toBe("关注了你");

    // 2. 14 custom with solved.accepted_notification on a topic: keeps topic title + customActionLabel
    expect(page.items[1].title).toBe("Tauri 打包问题请教");
    expect(page.items[1].customActionLabel).toBe("采纳了你的回答为解决方案");
    expect(page.items[1].excerpt || "").not.toContain("solved.accepted_notification");
    expect(notificationInlineActionLabel(page.items[1])).toBe("采纳了回答");

    // 3. 22 membership_request_accepted: rich Chinese group title
    expect(page.items[2].title).toBe("已通过加入群组「trust_level_3」的申请");
    expect(page.items[2].groupName).toBe("trust_level_3");

    // 4. Unknown i18n key never leaks raw English key into title
    expect(page.items[3].title).toBe("");
    expect(notificationFallbackVerb(page.items[3])).toBe("社区互动提醒");
  });

  it("distinguishes 36 watching_category_or_tag (with topicId) vs legacy follow (without topicId), post vs reply likes, and corner icons", () => {
    const watchCatTopic: NotificationItem = {
      id: 1,
      notificationType: 36,
      read: false,
      createdAt: "2026-12-11T10:00:00Z",
      topicId: 8888,
      postNumber: 1,
      title: "Claude Code 新版本发布",
      actorUsername: "wlz",
    };
    const legacyFollowNoTopic: NotificationItem = {
      id: 2,
      notificationType: 36,
      read: false,
      createdAt: "2026-12-11T10:00:00Z",
      title: "",
      actorUsername: "wenjuhe",
    };

    expect(notificationFallbackVerb(watchCatTopic)).toBe("发布了关注分类/标签的新帖");
    expect(notificationInlineActionLabel(watchCatTopic)).toBe("关注分类新帖");
    expect((resolveNotificationCornerIcon(watchCatTopic) as React.ReactElement).type).toBe(
      LinDoIcons.BellSelected
    );

    expect(notificationFallbackVerb(legacyFollowNoTopic)).toBe("关注了你");
    expect((resolveNotificationCornerIcon(legacyFollowNoTopic) as React.ReactElement).type).toBe(
      LinDoIcons.UserPlus
    );

    // Post #1 like vs floor #5 reply like
    expect(
      notificationFallbackVerb({ notificationType: 5, topicId: 100, postNumber: 1 })
    ).toBe("赞了你的主帖");
    expect(
      notificationFallbackVerb({ notificationType: 5, topicId: 100, postNumber: 5 })
    ).toBe("赞了你的回复");
    expect(
      notificationInlineActionLabel({ notificationType: 5, topicId: 100, postNumber: 1 })
    ).toBe("赞了主帖");
    expect(
      notificationInlineActionLabel({ notificationType: 5, topicId: 100, postNumber: 5 })
    ).toBe("赞了回复");

    // Bookmark reminder (24), edit (4), invitee accepted (8), Q&A comment (35), chat watched thread (40)
    expect((resolveNotificationCornerIcon({ ...watchCatTopic, notificationType: 24 }) as React.ReactElement).type).toBe(
      LinDoIcons.Bookmark
    );
    expect((resolveNotificationCornerIcon({ ...watchCatTopic, notificationType: 4 }) as React.ReactElement).type).toBe(
      LinDoIcons.Edit
    );
    expect((resolveNotificationCornerIcon({ ...legacyFollowNoTopic, notificationType: 8 }) as React.ReactElement).type).toBe(
      LinDoIcons.UserPlus
    );
    expect(notificationFallbackVerb({ notificationType: 35, topicId: 100 })).toBe("评论了问答帖子");
    expect(notificationFallbackVerb({ notificationType: 40, chatChannelId: 12 })).toBe(
      "关注的聊天串有新消息"
    );
  });

  it("renders '关注了你' for 800 follow without duplicate tag, and renders lightweight inline action tags on titled notifications in MessagesView", async () => {
    invokeMock.mockImplementation(async (cmd, args) => {
      if (cmd === "site_request" && String(args?.url).includes("/notifications.json")) {
        return {
          status: 200,
          body: JSON.stringify({
            notifications: [
              {
                id: 8101,
                notification_type: 800,
                read: false,
                created_at: "2026-12-11T10:00:00Z",
                data: { display_username: "wenjuhe" },
              },
              {
                id: 8102,
                notification_type: 801,
                read: false,
                topic_id: 9901,
                post_number: 1,
                fancy_title: "想要办一张外币卡",
                created_at: "2026-12-11T09:58:00Z",
                data: { display_username: "wlz" },
              },
              {
                id: 8103,
                notification_type: 22,
                read: true,
                created_at: "2026-12-11T09:50:00Z",
                data: { group_name: "trust_level_3" },
              },
            ],
          }),
        };
      }
      return { status: 200, body: "{}" };
    });

    const el = mountEl(
      React.createElement(MessagesView, {
        isAuthorized: true,
        isDark: true,
        currentUser: {
          userId: 1,
          username: "me",
          displayName: "Me",
          avatarTemplate: "",
          trustLevel: 3,
        },
        selectedTopicId: null,
        onOpenNotificationTopic: vi.fn(),
        onOpenChat: vi.fn(),
        onUnreadCleared: vi.fn(),
        onOpenAuth: vi.fn(),
        onTriggerVerify: vi.fn(),
      })
    );

    for (let i = 0; i < 5; i++) {
      await act(async () => {
        await new Promise((r) => setTimeout(r, 15));
      });
    }

    // Must NEVER display the vague placeholder "社区通知"!
    expect(el.textContent).not.toContain("社区通知");

    // 1. wenjuhe (800 follow): shows "关注了你" on line 2 and NO duplicate inline action tag on line 1
    expect(el.textContent).toContain("wenjuhe");
    expect(el.textContent).toContain("关注了你");

    // 2. wlz (801 following_created_topic): shows inline action tag "发布了新话题" on line 1 + topic title "想要办一张外币卡" on line 2
    const actionTags = Array.from(el.querySelectorAll('[data-notif-action-tag="1"]')).map(
      (n) => n.textContent
    );
    expect(actionTags).toEqual(["发布了新话题"]);
    expect(el.textContent).toContain("想要办一张外币卡");
    const dots = () => el.querySelectorAll('[role="img"][aria-label="未读"]');
    expect(dots()).toHaveLength(2);
    await act(async () => el.querySelector<HTMLButtonElement>('[data-msg-topic-id="9901"]')!.click());
    expect(dots()).toHaveLength(1);
    expect(dots()[0].closest("button")?.textContent).toContain("wenjuhe");

    // 3. Group membership accepted (22): shows "已通过加入群组「trust_level_3」的申请" cleanly once
    expect(el.textContent).toContain("已通过加入群组「trust_level_3」的申请");
  });
});
