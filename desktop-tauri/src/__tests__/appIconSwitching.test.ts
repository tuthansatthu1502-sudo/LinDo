import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, describe, expect, it } from "vitest";
import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import {
  DEFAULT_DESKTOP_APP_ICON,
  DESKTOP_ICON_ARTWORKS,
  normalizeDesktopAppIcon,
  parseDesktopAppIcon,
  resolveDesktopIconBackgroundHex,
  resolveDisplayedDesktopArtwork,
  VALID_DESKTOP_APP_ICONS,
} from "../lib/appIcons";
import { App } from "../App";
import { MascotIllustration } from "../components/MascotIllustration";
import { resolveAvatarUrl } from "../lib/palette";
import { DesktopAppIconProvider, UiVisualModeProvider, resolveUiVisualMode } from "../lib/uiVisualMode";
import type { UserPreferences } from "../lib/types";

describe("Desktop app icon switching & office remix icons", () => {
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
    document.documentElement.className = "";
    delete document.documentElement.dataset.themeStyle;
    delete document.documentElement.dataset.appIcon;
    document.documentElement.removeAttribute("style");
  });

  it("validates all 10 artworks, 33 icon keys, and hideMascot fallback rules", () => {
    expect(DESKTOP_ICON_ARTWORKS.map((a) => a.id)).toEqual([
      "happy",
      "classic",
      "wink",
      "surprised",
      "sleepy",
      "official",
      "code",
      "feather",
      "bolt",
      "chat",
    ]);
    expect(VALID_DESKTOP_APP_ICONS).toHaveLength(33);
    expect(normalizeDesktopAppIcon(undefined)).toBe(DEFAULT_DESKTOP_APP_ICON);
    expect(normalizeDesktopAppIcon(" BOLT_BLUE ")).toBe("bolt_blue");
    expect(normalizeDesktopAppIcon("bad_value")).toBe(DEFAULT_DESKTOP_APP_ICON);

    expect(resolveDesktopIconBackgroundHex("blue", false)).toBe("#1677FF");
    expect(resolveDesktopIconBackgroundHex("green", true)).toBe("#07C160");
    expect(resolveDesktopIconBackgroundHex("system", true)).toBe("#121212");

    // Mascot artwork falls back to official under hideMascot=true; office remix icons stay intact.
    expect(
      resolveDisplayedDesktopArtwork(parseDesktopAppIcon("happy_system").artwork, true).id
    ).toBe("official");
    for (const officeKey of ["code_white", "feather_black", "bolt_blue", "chat_green", "official_system"]) {
      const parsed = parseDesktopAppIcon(officeKey);
      expect(resolveDisplayedDesktopArtwork(parsed.artwork, true).id).toBe(parsed.artwork.id);
    }
  });

  it("switches desktop app icons from 我的 -> 应用图标, invokes set_desktop_app_icon, and respects hideMascot", async () => {
    mockWindows("main");
    const iconCalls: Array<{ key: string; pngBase64: string }> = [];
    const basePrefs: UserPreferences = {
      appearance: "dark",
      themeOption: "WARM_ORANGE",
      themeStyle: "standard",
      fontScale: 1.0,
      splitFraction: 0.42,
      compactFeed: true,
      defaultSearchExpanded: true,
      enableAnimations: false,
      showHomeMotto: false,
      autoOpenFirstTopic: false,
      keepOpenTopics: false,
      hideMascot: false,
      appIcon: "classic_amber",
      discoverSectionOrder: ["hot-topics", "categories", "tags", "ecosystem"],
    };

    mockIPC((cmd, args) => {
      const payload = (args ?? {}) as Record<string, unknown>;
      if (cmd === "bootstrap_state") {
        return {
          platform: "macos",
          isAuthorized: true,
          state: {
            currentUser: {
              userId: 1,
              username: "lucas",
              displayName: "Lucas",
              avatarTemplate: "",
              trustLevel: 3,
            },
            savedAccounts: [],
            preferences: basePrefs,
            readFloors: {},
            drafts: {},
            unreadNotifications: 0,
          },
        };
      }
      if (cmd === "set_desktop_app_icon") {
        const key = String(payload.key ?? "");
        const pngBase64 = String(payload.pngBase64 ?? "");
        iconCalls.push({ key, pngBase64 });
        return key;
      }
      if (cmd === "save_preferences") {
        return {};
      }
      if (cmd === "site_request") {
        const p = String(payload.path ?? "");
        if (p.includes("categories.json")) {
          return { status: 200, body: JSON.stringify({ category_list: { categories: [] } }) };
        }
        if (p.includes("/u/lucas.json")) {
          return { status: 200, body: JSON.stringify({ user: { id: 1, username: "lucas", name: "Lucas", trust_level: 3 } }) };
        }
        return { status: 200, body: JSON.stringify({ topic_list: { topics: [] }, users: [] }) };
      }
      if (cmd === "get_ech_status") {
        return { mode: "smart_auto", active: false, summary: "系统默认" };
      }
      return {};
    });

    const el = mount(React.createElement(App));
    await act(async () => {
      await new Promise((r) => setTimeout(r, 40));
    });

    // Open 我的 tab
    const profileBtn = Array.from(el.querySelectorAll("button")).find(
      (b) => b.textContent?.trim() === "我的"
    );
    expect(profileBtn).toBeTruthy();
    await act(async () => {
      profileBtn!.click();
    });

    // Expand 应用图标 row
    const appIconRowBtn = Array.from(el.querySelectorAll("button")).find((b) =>
      b.textContent?.includes("应用图标")
    );
    expect(appIconRowBtn).toBeTruthy();
    await act(async () => {
      appIconRowBtn!.click();
    });

    // All 10 artwork radios must be present (6 existing + 4 remixed office icons)
    for (const label of ["开心", "经典", "眨眼", "惊讶", "困困", "LINUX DO", "代码", "飞羽", "闪讯", "气泡"]) {
      expect(el.querySelector(`button[role="radio"][aria-label="${label}"]`)).not.toBeNull();
    }

    // Select 闪讯 -> picks bolt_blue
    const boltBtn = el.querySelector<HTMLButtonElement>('button[role="radio"][aria-label="闪讯"]');
    await act(async () => {
      boltBtn!.click();
    });
    expect(iconCalls.at(-1)?.key).toBe("bolt_blue");
    expect(el.querySelector('img[src="/brand/icons/bolt.svg"]')).not.toBeNull();

    // Switch background to 黑底 -> bolt_black
    const blackBgBtn = Array.from(el.querySelectorAll<HTMLButtonElement>('button[role="radio"]')).find(
      (b) => b.textContent?.trim() === "黑底"
    );
    expect(blackBgBtn).toBeTruthy();
    await act(async () => {
      blackBgBtn!.click();
    });
    expect(iconCalls.at(-1)?.key).toBe("bolt_black");

    // Select 气泡 -> defaults to chat_green
    const chatBtn = el.querySelector<HTMLButtonElement>('button[role="radio"][aria-label="气泡"]');
    await act(async () => {
      chatBtn!.click();
    });
    expect(iconCalls.at(-1)?.key).toBe("chat_green");
    expect(el.querySelector('img[src="/brand/icons/chat.svg"]')).not.toBeNull();

    // Select 飞羽 & 代码, then turn on 隐藏看板娘形象 -> office icon stays intact!
    const codeBtn = el.querySelector<HTMLButtonElement>('button[role="radio"][aria-label="代码"]');
    await act(async () => {
      codeBtn!.click();
    });
    expect(iconCalls.at(-1)?.key).toBe("code_white");

    const hideMascotSwitch = el.querySelector<HTMLButtonElement>(
      'button[role="switch"][aria-label="隐藏看板娘形象"]'
    );
    await act(async () => {
      hideMascotSwitch!.click();
    });
    expect(el.querySelector('img[src="/brand/icons/code.svg"]')).not.toBeNull();
    // Picker remains populated with real artworks even under hideMascot=true
    expect(el.querySelector('img[src="/brand/icons/feather.svg"]')).not.toBeNull();
    expect(document.documentElement.dataset.appIcon).toBe("code_white");
    expect(resolveAvatarUrl("")).toBe("/brand/icons/code.svg");
  });

  it("syncs loading/state MascotIllustration for non-mascot icons while keeping mascot poses for mascot icons", () => {
    const officeHost = mount(
      React.createElement(
        UiVisualModeProvider,
        { value: resolveUiVisualMode("standard", true) },
        React.createElement(
          DesktopAppIconProvider,
          { value: "bolt_blue" },
          React.createElement(MascotIllustration, { pose: "waiting", sizePx: 32, className: "lindo-mascot-sway" }),
          React.createElement(MascotIllustration, { pose: "greeting", sizePx: 80 })
        )
      )
    );
    expect(officeHost.querySelector('[data-office-mascot="bolt"][data-office-mascot-pose="waiting"] img[src="/brand/icons/bolt.svg"]')).not.toBeNull();
    expect(officeHost.querySelector('[data-office-mascot="bolt"][data-office-mascot-pose="greeting"] img[src="/brand/icons/bolt.svg"]')).not.toBeNull();
    expect(officeHost.querySelector('[data-standard-mascot-fallback="waiting"]')).toBeNull();

    act(() => {
      root!.render(
        React.createElement(
          UiVisualModeProvider,
          { value: resolveUiVisualMode("standard", false) },
          React.createElement(
            DesktopAppIconProvider,
            { value: "happy_white" },
            React.createElement(MascotIllustration, { pose: "waiting", sizePx: 32 })
          )
        )
      );
    });
    expect(officeHost.querySelector("[data-office-mascot]")).toBeNull();
    expect(officeHost.querySelector("img")).not.toBeNull();
  });
});
