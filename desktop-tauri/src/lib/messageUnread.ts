import type { NotificationItem } from "./types";

// A private topic may appear in the inbox and in several notification rows.
export function isPrivateNotice(item: NotificationItem): boolean {
  return item.isPrivateMessage === true || [6, 7].includes(item.notificationType);
}

export interface ForumBadges {
  notifications: number;
  privateMessages: number;
}

const count = (value: unknown) => {
  const n = Number(value);
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : 0;
};

export function splitSessionUnread(data: any): ForumBadges {
  const privateMessages = count(data?.unread_private_messages);
  const total = Math.max(
    count(data?.all_unread_notifications_count),
    count(data?.unread_notifications) + count(data?.unread_high_priority_notifications),
    privateMessages
  );
  return { notifications: total - privateMessages, privateMessages };
}

export function forumTotal(value: ForumBadges): number {
  return value.notifications + value.privateMessages;
}

export function resolveAuthoritativeUnreadCount(
  pageZeroItems: NotificationItem[],
  previousCount: number,
  pageSizeLimit = 60
): number {
  const pageUnread = pageZeroItems.filter((item) => !item.read && !isPrivateNotice(item)).length;
  if (pageZeroItems.length < pageSizeLimit || pageZeroItems.some(item => item.read)) {
    return pageUnread;
  }
  return Math.max(Math.max(0, previousCount), pageUnread);
}

export class ForumUnread {
  badges: ForumBadges = { notifications: 0, privateMessages: 0 };
  pageVersion = 0;
  pmVersion = 0;
  retryAt = 0;
  private inbox = new Map<number, number>();
  private notices = new Map<number, number>();
  private summaryPm = 0;

  private publish(notifications: number) {
    const privateMessages = Math.max(this.summaryPm, new Set([...this.inbox.keys(), ...this.notices.keys()]).size);
    if (notifications === this.badges.notifications && privateMessages === this.badges.privateMessages) return;
    this.badges = { notifications: Math.max(0, notifications), privateMessages };
  }

  readNotification() {
    this.pageVersion++;
    this.publish(this.badges.notifications - 1);
  }

  session(summary: ForumBadges, trustNotifications: boolean, hasPm: boolean) {
    if (hasPm) this.summaryPm = summary.privateMessages;
    this.publish(trustNotifications ? summary.notifications : this.badges.notifications);
  }

  list(items: NotificationItem[], previousTotal: number) {
    this.pageVersion++;
    this.notices.clear();
    for (const item of items) {
      if (item.read) continue;
      if (isPrivateNotice(item)) {
        const topic = item.topicId || -item.id;
        this.notices.set(topic, Math.max(this.notices.get(topic) ?? 0, item.postNumber ?? 1));
      }
    }
    const previous = previousTotal - Math.max(this.summaryPm, this.notices.size);
    this.publish(resolveAuthoritativeUnreadCount(items, previous));
  }

  markNotificationsRead() {
    // Dismissing a notification is not a receipt for reading the underlying PM.
    for (const [id, floor] of this.notices) {
      if (id > 0) this.inbox.set(id, Math.max(this.inbox.get(id) ?? 0, floor));
    }
    this.list([], 0);
  }

  inboxPage(rows: { id: number; highestPostNumber: number; postsCount: number; unseen?: boolean; unreadPosts: number }[], complete: boolean) {
    this.pmVersion++;
    if (complete) {
      this.inbox.clear();
      this.summaryPm = 0;
    }
    for (const row of rows) {
      const floor = Math.max(row.highestPostNumber, row.postsCount);
      if (row.unseen || row.unreadPosts > 0) this.inbox.set(row.id, floor);
      else {
        this.inbox.delete(row.id);
        if ((this.notices.get(row.id) ?? 0) <= floor) this.notices.delete(row.id);
      }
    }
    this.publish(this.badges.notifications);
  }

  readThrough(topic: number, floor: number) {
    const latest = Math.max(this.inbox.get(topic) ?? 0, this.notices.get(topic) ?? 0);
    if (!latest || latest > floor) return;
    this.pmVersion++;
    this.inbox.delete(topic);
    this.notices.delete(topic);
    this.summaryPm = Math.max(0, this.summaryPm - 1);
    this.publish(this.badges.notifications);
  }
}
