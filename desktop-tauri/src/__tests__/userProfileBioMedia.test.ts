/**
 * @vitest-environment jsdom
 */
import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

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

import { clearForumMediaBlobCache } from "../lib/forumMedia";
import { normalizeApiPathForDiag, redactDiagText } from "../lib/diagnostics";
import { sanitizeForumExcerpt } from "../lib/cooked";
import { PublicUserCardModal, SafeForumExcerptHtml } from "../components/SecondaryScreens";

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
  clearForumMediaBlobCache();
  if (typeof URL.createObjectURL !== "function") {
    URL.createObjectURL = vi.fn(() => "blob:https://lindo.localhost/hydrated-bio-img");
  } else {
    vi.spyOn(URL, "createObjectURL").mockReturnValue("blob:https://lindo.localhost/hydrated-bio-img");
  }
});

afterEach(() => {
  while (mounted.length > 0) {
    const { root, el } = mounted.pop()!;
    act(() => root.unmount());
    el.remove();
  }
  vi.restoreAllMocks();
});

describe("UserProfileModal & SafeForumExcerptHtml bio badge media (#177)", () => {
  it("hydrates bridged linux.do images in PublicUserCardModal bio without line-clamp-4 clipping and hides broken external badges cleanly", async () => {
    const origIntersectionObserver = globalThis.IntersectionObserver;
    class ImmediateIntersectionObserver {
      private cb: IntersectionObserverCallback;
      constructor(cb: IntersectionObserverCallback) {
        this.cb = cb;
      }
      observe(target: Element) {
        this.cb(
          [{ isIntersecting: true, target } as IntersectionObserverEntry],
          this as unknown as IntersectionObserver
        );
      }
      unobserve() {}
      disconnect() {}
    }
    (globalThis as Record<string, unknown>).IntersectionObserver = ImmediateIntersectionObserver;

    try {
      invokeMock.mockImplementation(async (cmd, args) => {
        if (cmd === "site_request" && String(args?.url).includes("/u/wenjuhe.json")) {
          return {
            status: 200,
            body: JSON.stringify({
              user: {
                id: 12345,
                username: "wenjuhe",
                name: "温酒和",
                trust_level: 3,
                avatar_template: "/user_avatar/linux.do/wenjuhe/{size}/1.png",
                bio_excerpt:
                  '<p><img src="/uploads/default/original/3X/a/b/tg.png" alt="TG Badge"> ' +
                  '<a href="https://t.me/pleasure_list"><img src="https://img.shields.io/badge/Telegram-Channel-blue" alt="Telegram Channel"></a><br>' +
                  "Pleasure list 愉悦清单~ (音乐频道)</p>",
              },
              badges: [],
            }),
          };
        }
        if (cmd === "site_request" && String(args?.url).includes("user_actions.json")) {
          return { status: 200, body: JSON.stringify({ user_actions: [] }) };
        }
        if (cmd === "site_fetch_media" && String(args?.url).includes("/uploads/default/original/3X/a/b/tg.png")) {
          return {
            status: 200,
            contentType: "image/png",
            dataBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
          };
        }
        return { status: 200, body: "{}" };
      });

      const el = mountEl(
        React.createElement(PublicUserCardModal, {
          username: "wenjuhe",
          isAuthorized: true,
          currentUsername: "tester",
          onStartPm: vi.fn(),
          onOpenTopic: vi.fn(),
          onClose: vi.fn(),
        })
      );

      // Pre-reserved modal height + geometry-matched skeleton while loading (zero vertical jump on hydration)
      const dialogCard = el.querySelector<HTMLElement>('[role="dialog"]');
      expect(dialogCard).not.toBeNull();
      expect(dialogCard!.className).toContain("h-[min(640px,84vh)]");
      expect(el.querySelector('[data-testid="public-user-card-skeleton"]')).not.toBeNull();

      // Flush async profile fetch + media bridge hydration
      for (let i = 0; i < 6; i++) {
        await act(async () => {
          await new Promise((r) => setTimeout(r, 10));
        });
      }
      expect(el.querySelector('[data-testid="public-user-card-skeleton"]')).toBeNull();
      expect(dialogCard!.className).toContain("h-[min(640px,84vh)]");

      const bio = el.querySelector<HTMLElement>('[data-testid="user-profile-bio-excerpt"]');
      expect(bio).not.toBeNull();
      // Must NOT use line-clamp-4 (which sliced the 4th line horizontally through characters!)
      expect(bio!.className).not.toContain("line-clamp-4");
      expect(bio!.className).toContain("max-h-[128px]");
      expect(bio!.className).toContain("overflow-y-auto");
      expect(bio!.textContent).toContain("Pleasure list 愉悦清单~ (音乐频道)");

      const imgs = bio!.querySelectorAll<HTMLImageElement>("img");
      expect(imgs).toHaveLength(2);

      // 1st img (/uploads/...) hydrated through authenticated site_fetch_media bridge into blob: URL!
      expect(imgs[0].getAttribute("src")).toBe("blob:https://lindo.localhost/hydrated-bio-img");
      expect(imgs[0].hasAttribute("data-lindo-src")).toBe(false);

      // 2nd img (external shields.io): simulate network/DNS load error -> hides broken [ ? ] img and inserts clean fallback pill!
      act(() => {
        imgs[1].dispatchEvent(new Event("error"));
      });
      expect(imgs[1].style.display).toBe("none");
      const fallback = bio!.querySelector('[data-excerpt-img-fallback="1"]');
      expect(fallback).not.toBeNull();
      expect(fallback!.textContent).toBe("Telegram Channel");
    } finally {
      (globalThis as Record<string, unknown>).IntersectionObserver = origIntersectionObserver;
    }
  });

  it("hides broken emoji image without injecting noisy :emoji: code pill when alt is an emoji shortcode", () => {
    const el = mountEl(
      React.createElement(SafeForumExcerptHtml, {
        html: '<p>你好 <img src="https://cdn.example.com/broken.png" alt=":wave:"></p>',
      })
    );
    const img = el.querySelector("img")!;
    act(() => {
      img.dispatchEvent(new Event("error"));
    });
    expect(img.style.display).toBe("none");
    expect(el.querySelector('[data-excerpt-img-fallback="1"]')).toBeNull();
  });

  it("upgrades http:// badge image URLs to https:// for Tauri CSP and redacts /follow/<username> in diagnostics (#178)", () => {
    const html = sanitizeForumExcerpt('<p><img src="http://img.shields.io/badge/music-channel-green" alt="Music"></p>');
    const doc = new DOMParser().parseFromString(html, "text/html");
    expect(doc.querySelector("img")?.getAttribute("src")).toBe(
      "https://img.shields.io/badge/music-channel-green"
    );

    expect(redactDiagText("PUT https://linux.do/follow/wenjuhe.json -> 200")).toBe(
      "PUT https://linux.do/follow/<REDACTED_USER>.json -> 200"
    );
    expect(normalizeApiPathForDiag("https://linux.do/follow/wenjuhe.json")).toBe(
      "/follow/:user.json"
    );
  });
});
