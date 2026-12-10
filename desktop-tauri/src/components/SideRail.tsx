import { navigationOrder, type NavItem } from "../lib/customization";
import React from "react";
import type { MainTab } from "../lib/types";
import { handleTitlebarMouseDown } from "../lib/api";
import { LinDoIcons } from "./LinDoIcons";

interface SideRailProps {
  chatUnread?: boolean;
  navOrder?: string[];
  currentTab: MainTab;
  isDark: boolean;
  unreadCount: number;
  hasUpdate?: boolean;
  isMacos: boolean;
  cfAttentionNeeded?: boolean;
  connectionPending?: boolean;
  verifyActive?: boolean;
  onSelectTab: (tab: MainTab) => void;
  onOpenSearch?: () => void;
  onPublishClick: () => void;
  onToggleTheme: () => void;
  onTriggerVerify?: () => void;
}

export const SideRail: React.FC<SideRailProps> = ({
  navOrder,
  chatUnread,
  currentTab,
  isDark,
  unreadCount,
  hasUpdate = false,
  isMacos,
  cfAttentionNeeded = false,
  connectionPending = false,
  verifyActive = false,
  onSelectTab,
  onOpenSearch,
  onPublishClick,
  onToggleTheme,
  onTriggerVerify,
}) => {

  const renderTab = (
    tab: MainTab | "SEARCH",
    label: string,
    iconNode: (selected: boolean) => React.ReactNode,
    badge?: number,
    showDot?: boolean
  ) => {
    const selected = currentTab === tab;
    const isHomeMascot = tab === "HOME";
    const badgeText = badge && badge > 0 ? (badge > 99 ? "99+" : String(badge)) : null;

    return (
      <button
        key={tab}
        type="button"
        onClick={() => tab === "SEARCH" ? onOpenSearch?.() : onSelectTab(tab)}
        className={`lindo-no-drag group relative flex ${
          isHomeMascot ? "h-[56px]" : "h-[52px]"
        } w-full items-center justify-center cursor-pointer select-none`}
      >
        {selected && (
          <span
            className="pointer-events-none absolute left-0 top-1/2 h-[22px] w-[3px] -translate-y-1/2 rounded-r-full"
            style={{
              backgroundColor: "var(--brand-gold)",
              boxShadow: "0 0 8px color-mix(in srgb, var(--brand-gold) 42%, transparent)",
            }}
          />
        )}
        <div
          className={`lindo-interactive flex ${
            isHomeMascot ? "h-[50px]" : "h-[46px]"
          } w-[54px] flex-col items-center justify-center gap-[3px] rounded-[11px]`}
          style={{
            backgroundColor: selected
              ? "color-mix(in srgb, var(--brand-gold) 9%, transparent)"
              : undefined,
          }}
        >
          <div
            className={`relative flex items-center justify-center ${
              isHomeMascot ? "h-[28px] w-[30px]" : "h-[22px] w-[26px]"
            }`}
          >
            <div
              className={`flex items-center justify-center transition-colors duration-150 ${
                isHomeMascot ? "h-[28px] w-[28px]" : "h-[21px] w-[21px]"
              }`}
              style={{
                color: selected ? "var(--brand-gold)" : "var(--ink-secondary)",
                opacity: isHomeMascot ? 1 : selected ? 1 : 0.84,
              }}
            >
              {iconNode(selected)}
            </div>
            {tab === "MESSAGES" && chatUnread && (
              <span role="img" aria-label="有未读聊天" className={`absolute -top-1 ${badgeText ? "-left-1" : "-right-1"} h-2 w-2 rounded-full bg-red-500`} />
            )}
            {badgeText ? (
              <span
                className="absolute -top-[4px] -right-[8px] flex h-[15px] min-w-[15px] items-center justify-center rounded-full px-1 text-[9px] font-bold leading-none tabular-nums"
                style={{
                  backgroundColor: "var(--brand-gold)",
                  color: isDark ? "#101217" : "#FFFFFF",
                }}
              >
                {badgeText}
              </span>
            ) : showDot ? (
              <span
                className="absolute -top-[1px] -right-[2px] h-[7px] w-[7px] rounded-full"
                style={{ backgroundColor: "var(--brand-gold)" }}
              />
            ) : null}
          </div>
          <span
            className="text-[10.5px] font-medium leading-tight transition-colors duration-150"
            style={{
              color: selected ? "var(--brand-gold)" : "var(--ink-secondary)",
              opacity: selected ? 1 : 0.86,
            }}
          >
            {label}
          </span>
        </div>
      </button>
    );
  };

  const items: Record<NavItem, React.ReactNode> = {
    HOME: renderTab("HOME", "首页", (selected) => (
      <img
        src="/brand/lindo-mark.svg"
        alt="首页"
        className="h-[29px] w-[29px] object-contain pointer-events-none"
        style={{ opacity: selected ? 1 : 0.85 }}
      />
    )),

    DISCOVER: renderTab("DISCOVER", "发现", (selected) =>
      selected ? <LinDoIcons.CompassSelected size={19.5} /> : <LinDoIcons.Compass size={19.5} />
    ),

    PUBLISH: <button key="PUBLISH"
      type="button"
      onClick={onPublishClick}
      title="发布新话题"
      className="lindo-no-drag group flex w-full items-center justify-center py-[3px] cursor-pointer select-none"
    >
      <div className="lindo-interactive flex w-[54px] flex-col items-center rounded-[11px] py-[4px]">
        <div
          className="flex h-[36px] w-[36px] items-center justify-center rounded-full transition-colors duration-150"
          style={{
            backgroundColor: "var(--tonal-pill)",
            color: "var(--brand-gold)",
            border: "0.5px solid var(--hairline)",
          }}
        >
          <LinDoIcons.Plus size={18} />
        </div>
        <span
          className="mt-[4px] text-[10.5px] font-medium leading-tight transition-colors duration-150"
          style={{ color: "var(--ink-secondary)" }}
        >
          发布
        </span>
      </div>
    </button>,

    MESSAGES: renderTab(
      "MESSAGES",
      "消息",
      (selected) =>
        selected ? <LinDoIcons.BellSelected size={19.5} /> : <LinDoIcons.Bell size={19.5} />,
      unreadCount
    ),

    SEARCH: renderTab("SEARCH", "搜索", () => <LinDoIcons.Search size={19.5} />),
    PROFILE: renderTab(
      "PROFILE",
      "我的",
      (selected) =>
        selected ? <LinDoIcons.UserSelected size={19.5} /> : <LinDoIcons.User size={19.5} />,
      undefined,
      hasUpdate
    ),
  };

  return (
    <aside
      data-fixed-scale="1"
      className="lindo-glass-rail lindo-hairline-r relative z-20 flex h-full shrink-0 flex-col items-center justify-between select-none"
      style={{
        width: isMacos ? 76 : 72,
        paddingBottom: 14,
      }}
    >
      <div className="flex w-full flex-col items-center">
        {/* 仅顶部窗口控制栏留白区支持拖拽窗口，绝不拦截下方导航与截图拖选 */}
        <div
          onMouseDown={handleTitlebarMouseDown}
          className="w-full shrink-0"
          style={{ height: isMacos ? 38 : 14 }}
        />

        <div className="flex w-full flex-col items-center gap-[2px]">
          {navigationOrder(navOrder).map((id) => items[id])}

          {/* 明暗外观快速切换（上移至「我的」正下方，为底部留出与评论框平行的收折耳扣区） */}
          <div
            className="my-1.5 h-[0.5px] w-5 rounded-full"
            style={{ backgroundColor: "var(--hairline)" }}
          />
          <button
            type="button"
            onClick={onToggleTheme}
            title={isDark ? "切换为浅色外观" : "切换为深色外观"}
            className="lindo-no-drag lindo-interactive flex h-9 w-9 items-center justify-center rounded-full"
            style={{ color: "var(--ink-secondary)" }}
          >
            {isDark ? <LinDoIcons.Sun size={18} /> : <LinDoIcons.Moon size={18} />}
          </button>

          {(cfAttentionNeeded || verifyActive || connectionPending) && onTriggerVerify && (
            <button
              type="button"
              data-testid={connectionPending ? "siderail-reconnect" : "siderail-shield-verify"}
              onMouseDown={(e) => e.preventDefault()}
              onClick={onTriggerVerify}
              title={connectionPending ? "重试论坛连接" : verifyActive ? "安全校验中…" : "需要站点安全确认 · 点击验证"}
              aria-label={connectionPending ? "重试论坛连接" : verifyActive ? "安全校验中" : "需要站点安全确认，点击验证"}
              className="lindo-no-drag lindo-interactive relative mt-1.5 flex h-9 w-9 items-center justify-center rounded-full cursor-pointer select-none"
              style={{
                color: "var(--brand-gold)",
                backgroundColor: "color-mix(in srgb, var(--brand-gold) 13%, transparent)",
                border: "0.5px solid color-mix(in srgb, var(--brand-gold) 34%, transparent)",
              }}
            >
              {connectionPending ? <LinDoIcons.Refresh size={17.5} /> : <LinDoIcons.ShieldCheck
                size={17.5}
                className={verifyActive ? "animate-pulse" : undefined}
              />}
              {!connectionPending && <span
                className="pointer-events-none absolute top-[5px] right-[5px] h-[6.5px] w-[6.5px] rounded-full animate-pulse"
                style={{
                  backgroundColor: "var(--brand-gold)",
                  boxShadow: "0 0 6px color-mix(in srgb, var(--brand-gold) 65%, transparent)",
                }}
              />}
            </button>
          )}
        </div>
      </div>
    </aside>
  );
};
