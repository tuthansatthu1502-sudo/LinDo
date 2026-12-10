import type { DiscoverSectionId, MainTab } from "./types";

export type NavItem = MainTab | "PUBLISH" | "SEARCH";
export const navLabels: Record<NavItem, string> = {
  HOME: "首页", DISCOVER: "发现", PUBLISH: "发布", MESSAGES: "消息", SEARCH: "搜索", PROFILE: "我的",
};
export const defaultNavOrder = Object.keys(navLabels) as NavItem[];

export const discoverSectionLabels: Record<DiscoverSectionId, string> = {
  "hot-topics": "热门话题",
  categories: "社区版块",
  tags: "热门标签",
  ecosystem: "官方生态",
};
export const defaultDiscoverSectionOrder: DiscoverSectionId[] = [
  "hot-topics",
  "categories",
  "tags",
  "ecosystem",
];

export function navigationOrder(saved?: readonly string[]): NavItem[] {
  const known = (saved ?? []).filter((id): id is NavItem => defaultNavOrder.includes(id as NavItem));
  return [...new Set([...known, ...defaultNavOrder])];
}

export function discoverSectionOrder(saved?: readonly string[]): DiscoverSectionId[] {
  const known = (saved ?? []).filter((id): id is DiscoverSectionId =>
    defaultDiscoverSectionOrder.includes(id as DiscoverSectionId)
  );
  return [...new Set([...known, ...defaultDiscoverSectionOrder])];
}

export function moveOrderItem<T>(order: readonly T[], from: number, to: number): T[] {
  const next = [...order];
  next.splice(to, 0, next.splice(from, 1)[0]);
  return next;
}

export function moveNavItem(order: NavItem[], from: number, to: number): NavItem[] {
  return moveOrderItem(order, from, to);
}
