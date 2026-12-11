import fs from "node:fs";
import path from "node:path";
import { describe, expect, it, vi } from "vitest";

const ROOT = path.resolve(__dirname, "../..");
const BRIDGE_RS = fs.readFileSync(path.join(ROOT, "src-tauri/src/bridge.rs"), "utf8");
const MACOS_BRIDGE_M = fs.readFileSync(
  path.join(ROOT, "src-tauri/native/macos_webkit_bridge.m"),
  "utf8"
);
const LIB_RS = fs.readFileSync(path.join(ROOT, "src-tauri/src/lib.rs"), "utf8");
const APP_TSX = fs.readFileSync(path.join(ROOT, "src/App.tsx"), "utf8");

function extractNeutralizeJs(): string {
  const match = BRIDGE_RS.match(
    /pub\(crate\) const NEUTRALIZE_HIDDEN_BRIDGE_DOCUMENT_JS: &str = r#"([\s\S]*?)"#;/
  );
  if (!match) {
    throw new Error("Could not extract NEUTRALIZE_HIDDEN_BRIDGE_DOCUMENT_JS from bridge.rs");
  }
  return match[1];
}

function runNeutralizeInDom(
  urlStr: string,
  html: string,
  extraWindowProps?: Record<string, unknown>
) {
  const parsed = new URL(urlStr);
  const doc = new DOMParser().parseFromString(html, "text/html");

  const stopSpy = vi.fn();
  const busStopSpy = vi.fn();
  const callbacks = [{ channel: "/latest" }];
  const videoPauseSpy = vi.fn();
  const videoLoadSpy = vi.fn();
  const trackStopSpy = vi.fn();
  const animCancelSpy = vi.fn();
  const setIntervalSpy = vi.fn(() => 42);
  const clearIntervalSpy = vi.fn();

  (doc as unknown as { getAnimations: () => Array<{ cancel: () => void }> }).getAnimations = () => [
    { cancel: animCancelSpy },
  ];
  doc.querySelectorAll("video, audio").forEach((m) => {
    const media = m as unknown as {
      pause: () => void;
      load: () => void;
      srcObject: { getTracks: () => Array<{ stop: () => void }> } | null;
    };
    media.pause = videoPauseSpy;
    media.load = videoLoadSpy;
    media.srcObject = { getTracks: () => [{ stop: trackStopSpy }] };
  });

  const mockLocation = {
    origin: parsed.origin,
    hostname: parsed.hostname,
    pathname: parsed.pathname,
    href: parsed.href,
  };

  const mockWindow: Record<string, unknown> = {
    stop: stopSpy,
    MessageBus: { stop: busStopSpy, callbacks },
    location: mockLocation,
    document: doc,
    ...extraWindowProps,
  };

  const js = extractNeutralizeJs();
  const runner = new Function(
    "window",
    "document",
    "location",
    "setInterval",
    "clearInterval",
    js
  );
  runner(mockWindow, doc, mockLocation, setIntervalSpy, clearIntervalSpy);

  return {
    window: mockWindow,
    document: doc,
    location: mockLocation,
    stopSpy,
    busStopSpy,
    callbacks,
    videoPauseSpy,
    videoLoadSpy,
    trackStopSpy,
    animCancelSpy,
    setIntervalSpy,
    clearIntervalSpy,
  };
}

describe("Hidden bridge document neutralization (Root Cause B)", () => {
  it("strips heavy Discourse DOM/styles/media on https://linux.do/about while preserving CSRF and origin marker", () => {
    const html = `<!doctype html>
      <html style="background-image:url(anim.gif)">
        <head>
          <title>关于 - LINUX DO</title>
          <meta name="csrf-token" content="tok_abc_123" />
          <link rel="stylesheet" href="/stylesheets/common_theme_138.css" />
          <link rel="preload" href="/assets/discourse.js" as="script" />
          <style>.holo { animation: spin 1s infinite; }</style>
          <script src="/assets/ember.js"></script>
        </head>
        <body style="overflow:hidden">
          <header class="d-header">Header</header>
          <img src="https://linux.do/user_avatar/admin.gif" srcset="a.gif 2x" />
          <picture><img src="b.webp" /></picture>
          <video src="v.mp4"></video>
          <audio src="a.mp3"></audio>
          <iframe src="https://example.com/embed"></iframe>
          <svg><circle r="10" /></svg>
          <canvas></canvas>
        </body>
      </html>`;

    const res = runNeutralizeInDom("https://linux.do/about", html);

    expect(res.stopSpy).toHaveBeenCalledTimes(1);
    expect(res.busStopSpy).toHaveBeenCalledTimes(1);
    expect(res.callbacks).toHaveLength(0);
    expect(res.videoPauseSpy).toHaveBeenCalledTimes(2);
    expect(res.videoLoadSpy).toHaveBeenCalledTimes(2);
    expect(res.trackStopSpy).toHaveBeenCalledTimes(2);
    expect(res.animCancelSpy).toHaveBeenCalledTimes(1);

    // Preserves CSRF in both window.__lindoCsrf and <meta name="csrf-token">
    expect(res.window.__lindoCsrf).toBe("tok_abc_123");
    expect(res.document.querySelector('meta[name="csrf-token"]')?.getAttribute("content")).toBe(
      "tok_abc_123"
    );

    // Marks neutralized bridge document and injects animation-kill stylesheet
    expect(
      res.document.querySelector('meta[name="lindo-bridge-document"]')?.getAttribute("content")
    ).toBe("1");
    expect(res.document.getElementById("__lindo_bridge_quiet")?.textContent).toContain(
      "animation:none!important"
    );

    // Strips all heavy elements and body contents
    expect(res.document.body.children.length).toBe(0);
    expect(res.document.body.getAttribute("style")).toBeNull();
    expect(res.document.documentElement.getAttribute("style")).toBeNull();
    expect(
      res.document.querySelectorAll(
        'link[rel="stylesheet"], link[rel="preload"], img, picture, video, audio, iframe, svg, script, canvas'
      )
    ).toHaveLength(0);
    expect(res.document.querySelectorAll("style")).toHaveLength(1);
    expect(res.location.origin).toBe("https://linux.do");
  });

  it("does not overwrite window.__lindoCsrf from DOM when __lindoIgnoreDomCsrf is true", () => {
    const html = `<html><head><meta name="csrf-token" content="stale_anon_tok" /></head><body><img src="x.gif" /></body></html>`;
    const res = runNeutralizeInDom("https://linux.do/about", html, {
      __lindoCsrf: null,
      __lindoIgnoreDomCsrf: true,
    });

    expect(res.window.__lindoCsrf).toBeNull();
    expect(res.document.querySelector('meta[name="lindo-bridge-document"]')).not.toBeNull();
    expect(res.document.querySelectorAll("img")).toHaveLength(0);
  });

  it.each([
    [
      "https://linux.do/challenge",
      "<html><head><title>Verify</title></head><body><div id='keep'>ok</div></body></html>",
    ],
    [
      "https://linux.do/challenge/step",
      "<html><head><title>Verify</title></head><body><div id='keep'>ok</div></body></html>",
    ],
    [
      "https://linux.do/login",
      "<html><head><title>Login</title></head><body><div id='keep'>ok</div></body></html>",
    ],
    [
      "https://linux.do/session/otp/abc123",
      "<html><head><title>OTP</title></head><body><div id='keep'>ok</div></body></html>",
    ],
    [
      "https://example.com/about",
      "<html><head><title>Other</title></head><body><div id='keep'>ok</div></body></html>",
    ],
    [
      "https://linux.do/about",
      "<html><head><title>Just a moment...</title></head><body><div id='keep'>ok</div></body></html>",
    ],
    [
      "https://linux.do/about",
      "<html><head><title>About</title></head><body><form id='challenge-form'><div id='keep'>ok</div></form></body></html>",
    ],
    [
      "https://linux.do/about",
      "<html><head><title>About</title></head><body><div class='cf-turnstile'></div><div id='keep'>ok</div></body></html>",
    ],
  ])("refuses to neutralize protected URL/challenge document: %s", (url, html) => {
    const res = runNeutralizeInDom(url, html);

    expect(res.stopSpy).not.toHaveBeenCalled();
    expect(res.busStopSpy).not.toHaveBeenCalled();
    expect(res.document.getElementById("keep")).not.toBeNull();
    expect(res.document.querySelector('meta[name="lindo-bridge-document"]')).toBeNull();
    expect(res.document.getElementById("__lindo_bridge_quiet")).toBeNull();
  });
});

describe("Native WKWebView 1x1 hidden frame, window-focus event, and App.tsx wiring", () => {
  it("uses real desktop viewport at init for hidden CF challenges, parks hidden WKWebView to 1x1 via parkHiddenFrame/hide, and restores cardW x bodyH when shown", () => {
    expect(MACOS_BRIDGE_M).toContain("initWithFrame:NSMakeRect(0, 0, 1024, 700)");
    expect(MACOS_BRIDGE_M).toContain("parkHiddenFrame");
    expect(MACOS_BRIDGE_M).toContain("[_web setFrame:NSMakeRect(0, 0, 1, 1)];");
    expect(MACOS_BRIDGE_M).toContain("[_web setFrame:NSMakeRect(0, 0, cardW, bodyH)];");
    expect(MACOS_BRIDGE_M).toContain("pendingHiddenRecoveryNeutralize");
    expect(MACOS_BRIDGE_M).toContain("neutralizeHiddenBridgeDocument:");
  });

  it("emits lindo://window-focus from Rust WindowEvent::Focused and hides to tray", () => {
    expect(LIB_RS).toContain('window.emit("lindo://window-focus", *focused)');
    expect(LIB_RS).toContain('window.emit("lindo://window-focus", false)');
  });

  it("wires enableAnimations, lindo://window-focus, and non-permanent willChange in App.tsx", () => {
    expect(APP_TSX).toMatch(
      /resolveUiVisualMode\(\s*preferences\.themeStyle,\s*preferences\.hideMascot,\s*preferences\.enableAnimations\s*\)/
    );
    expect(APP_TSX).toContain('listen<boolean>("lindo://window-focus"');
    expect(APP_TSX).toContain("setWindowFocusedState(Boolean(ev.payload))");
    expect(APP_TSX).not.toContain('willChange: isDraggingSplit ? "auto" : "width, opacity"');
    expect(APP_TSX).not.toContain('willChange: isDraggingSplit ? "auto" : "opacity"');
    expect(APP_TSX).toContain(
      'willChange: !isDraggingSplit && paneAnimKind !== null ? "width, opacity" : undefined'
    );
    expect(APP_TSX).toContain(
      'willChange: !isDraggingSplit && paneAnimKind !== null ? "opacity" : undefined'
    );
  });
});
