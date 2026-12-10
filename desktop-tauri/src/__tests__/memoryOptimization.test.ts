import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import fs from "node:fs";
import path from "node:path";

const { invokeMock } = vi.hoisted(() => ({
  invokeMock: vi.fn(),
}));

vi.mock("@tauri-apps/api/core", () => ({
  invoke: invokeMock,
}));

import {
  clearForumMediaBlobCache,
  fetchForumMediaBlobUrl,
  getForumMediaCacheStats,
  MAX_BLOB_CACHE_TOTAL_BYTES,
} from "../lib/forumMedia";
import { observeCookedRichContent } from "../lib/richDecorators";
import {
  clearCookedMemoryCaches,
  extractPostReplyPreview,
  getCookedCacheStats,
  prepareCookedHtmlCached,
} from "../lib/cooked";
import { buildDiagReport } from "../lib/diagnostics";
import { observeScrollActivity } from "../lib/scrollActivity";
import "../lib/api";

describe("Windows & Desktop memory optimization guards", () => {
  const originalCreateObjectURL = URL.createObjectURL;
  const originalRevokeObjectURL = URL.revokeObjectURL;
  const originalFetch = globalThis.fetch;
  let blobCounter = 0;
  let revokedUrls: string[] = [];

  beforeEach(() => {
    invokeMock.mockReset();
    clearForumMediaBlobCache();
    clearCookedMemoryCaches();
    blobCounter = 0;
    revokedUrls = [];

    URL.createObjectURL = vi.fn(() => `blob:lindo-test-${++blobCounter}`);
    URL.revokeObjectURL = vi.fn((u: string) => {
      revokedUrls.push(u);
    });
  });

  afterEach(() => {
    clearForumMediaBlobCache();
    clearCookedMemoryCaches();
    URL.createObjectURL = originalCreateObjectURL;
    URL.revokeObjectURL = originalRevokeObjectURL;
    globalThis.fetch = originalFetch;
  });

  it("evicts oldest Blob URLs by byte budget before entry count limit is reached", async () => {
    const chunkBytes = 20 * 1024 * 1024; // 20 MB each; 3 chunks = 60 MB > 56 MB budget
    globalThis.fetch = vi.fn(async () => ({
      blob: async () => ({ size: chunkBytes } as Blob),
    })) as any;

    invokeMock.mockResolvedValue({
      status: 200,
      contentType: "image/png",
      dataBase64: "AAAA",
    });

    const b1 = await fetchForumMediaBlobUrl("https://linux.do/uploads/default/original/1X/a.png");
    const b2 = await fetchForumMediaBlobUrl("https://linux.do/uploads/default/original/1X/b.png");
    expect(b1).toBe("blob:lindo-test-1");
    expect(b2).toBe("blob:lindo-test-2");
    expect(getForumMediaCacheStats().entries).toBe(2);
    expect(getForumMediaCacheStats().bytes).toBe(40 * 1024 * 1024);
    expect(revokedUrls).toEqual([]);

    // Adding a 3rd 20MB blob pushes total to 60MB > 56MB budget, so oldest (b1) MUST be revoked
    const b3 = await fetchForumMediaBlobUrl("https://linux.do/uploads/default/original/1X/c.png");
    expect(b3).toBe("blob:lindo-test-3");
    expect(revokedUrls).toEqual(["blob:lindo-test-1"]);
    const stats = getForumMediaCacheStats();
    expect(stats.entries).toBe(2);
    expect(stats.bytes).toBeLessThanOrEqual(MAX_BLOB_CACHE_TOTAL_BYTES);
  });

  it("handles oversized HTTP 413 bridge response cleanly without caching empty blobs", async () => {
    invokeMock.mockResolvedValue({
      status: 413,
      contentType: "video/mp4",
      dataBase64: "",
    });
    const res = await fetchForumMediaBlobUrl("https://linux.do/uploads/default/original/1X/huge.mp4");
    expect(res).toBeNull();
    expect(getForumMediaCacheStats().entries).toBe(0);
  });

  it("defers same-origin <video> binary bridge until user clicks while still hydrating poster thumbnails", async () => {
    globalThis.fetch = vi.fn(async () => ({
      blob: async () => ({ size: 1024 } as Blob),
    })) as any;
    invokeMock.mockResolvedValue({
      status: 200,
      contentType: "image/jpeg",
      dataBase64: "AAAA",
    });

    const container = document.createElement("div");
    container.innerHTML = `<video controls preload="metadata" data-lindo-poster-src="https://linux.do/uploads/default/poster.jpg" data-lindo-media-src="https://linux.do/uploads/default/clip.mp4"></video>`;
    document.body.appendChild(container);

    const cleanup = observeCookedRichContent(container);
    await new Promise((r) => setTimeout(r, 80));

    // Only the lightweight poster should have been fetched automatically, NEVER the full mp4 video
    const calledUrls = invokeMock.mock.calls.map((c) => c[1]?.url);
    expect(calledUrls).toEqual(["https://linux.do/uploads/default/poster.jpg"]);

    const loadBtn = container.querySelector<HTMLButtonElement>(".lindo-media-load-btn");
    expect(loadBtn).not.toBeNull();
    expect(loadBtn?.textContent).toContain("视频");

    // Clicking the load button triggers on-demand video fetch
    invokeMock.mockResolvedValueOnce({
      status: 200,
      contentType: "video/mp4",
      dataBase64: "BBBB",
    });
    loadBtn?.click();
    await new Promise((r) => setTimeout(r, 80));

    const calledUrlsAfterClick = invokeMock.mock.calls.map((c) => c[1]?.url);
    expect(calledUrlsAfterClick).toContain("https://linux.do/uploads/default/clip.mp4");
    expect(container.querySelector(".lindo-media-load-btn")).toBeNull();

    cleanup();
    container.remove();
  });

  it("bounds cooked HTML caches, skips oversized snippets, and clears cleanly", () => {
    const huge = `<p>${"a".repeat(20_000)}</p>`;
    prepareCookedHtmlCached(huge);
    expect(getCookedCacheStats().shortCooked).toBe(0);

    for (let i = 0; i < 360; i += 1) {
      prepareCookedHtmlCached(`<p>boost-${i}</p>`);
      extractPostReplyPreview(i, `<p>reply-${i}</p>`);
    }
    const stats = getCookedCacheStats();
    expect(stats.shortCooked).toBeLessThanOrEqual(300);
    expect(stats.replyPreview).toBeLessThanOrEqual(320);

    clearCookedMemoryCaches();
    expect(getCookedCacheStats()).toEqual({ shortCooked: 0, replyPreview: 0 });
  });

  it("emits WindowsMem and ClientMemory telemetry in exported diagnostic reports", () => {
    const report = buildDiagReport("1.1.58", true, "ALL", {
      os: "windows",
      arch: "x86_64",
      originReady: true,
      verifying: false,
      bootstrapChallenged: false,
      cfAttentionNotified: false,
      hasCookieT: true,
      hasForumSession: true,
      hasCfClearance: true,
      savedAccountsCount: 1,
      rateLimitRemainMs: 0,
      fgChallengeRemainMs: 0,
      bgChallengeRemainMs: 0,
      mediaCooldownRemainMs: 0,
      challenge429Streak: 0,
      mediaCacheEntries: 3,
      mediaCacheBytes: 12345,
      memoryDiag:
        "hostPriv=38.2MB(ws=49.0MB) | webview2Total=12p/310.5MB (main:6p/190.0MB[renderer=110.0MB]; forum:6p/120.5MB[renderer=64.0MB]) | windows(bridge=hidden, forumBrowser=closed)",
    });

    expect(report).toContain("WindowsMem   : hostPriv=38.2MB");
    expect(report).toContain("webview2Total=12p/310.5MB");
    expect(report).toContain("ClientMemory :");
    expect(report).toContain("mediaBlob[");
    expect(report).toContain("cookedCache[");
    expect(report).toContain("apiCache[");
  });

  it("toggles html.lindo-page-hidden when document visibility changes", () => {
    const hiddenSpy = vi.spyOn(document, "hidden", "get");
    hiddenSpy.mockReturnValue(false);
    const cleanup = observeScrollActivity();
    expect(document.documentElement.classList.contains("lindo-page-hidden")).toBe(false);

    hiddenSpy.mockReturnValue(true);
    document.dispatchEvent(new Event("visibilitychange"));
    expect(document.documentElement.classList.contains("lindo-page-hidden")).toBe(true);

    hiddenSpy.mockReturnValue(false);
    document.dispatchEvent(new Event("visibilitychange"));
    expect(document.documentElement.classList.contains("lindo-page-hidden")).toBe(false);

    cleanup();
    hiddenSpy.mockRestore();
  });

  it("keeps Windows WebView2 browser destruction & low-memory lifecycle wired without touching CF invariants", () => {
    const winBridgePath = path.resolve(__dirname, "../../src-tauri/src/win_webview_bridge.rs");
    const winBridgeSrc = fs.readFileSync(winBridgePath, "utf8");
    // Built-in browser window must NOT prevent_close() + hide() forever
    expect(winBridgeSrc).toContain("ICoreWebView2_19");
    expect(winBridgeSrc).toContain("SetMemoryUsageTargetLevel");
    expect(winBridgeSrc).toContain("ICoreWebView2Environment8");
    expect(winBridgeSrc).toContain("GetProcessInfos");
    expect(winBridgeSrc).toContain("build_win_async_cancel_js");
    // Ensure forum-browser close trap is gone while bridge-host still hides cleanly
    expect(winBridgeSrc.match(/prevent_close\(\)/g)?.length).toBe(1);
    // Preserve zero-init-script Cloudflare invariant on Windows WebView2
    expect(winBridgeSrc).not.toContain("initialization_script");
    expect(winBridgeSrc).not.toContain("TrySuspend");
  });
});
