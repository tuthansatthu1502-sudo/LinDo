import fs from "node:fs";
import path from "node:path";
import { afterEach, describe, expect, it } from "vitest";

const DESKTOP_ROOT = path.resolve(__dirname, "../..");
const APP_CSS_PATH = path.join(DESKTOP_ROOT, "src/styles/app.css");
const MAIN_TSX_PATH = path.join(DESKTOP_ROOT, "src/main.tsx");
const PLATFORM_BRIDGE_RS_PATH = path.join(DESKTOP_ROOT, "src-tauri/src/platform_bridge.rs");
const LINUX_BRIDGE_RS_PATH = path.join(DESKTOP_ROOT, "src-tauri/src/linux_webview_bridge.rs");

function readUtf8(filePath: string): string {
  return fs.readFileSync(filePath, "utf8");
}

/**
 * Strips Tailwind directives (`@import`, `@theme`) so the rest of `app.css` can be
 * mounted directly inside jsdom `<style>` for real CSS selector/cascade evaluation.
 */
function sanitizeCssForJsdom(css: string): string {
  return css
    .replace(/@import\s+[^;]+;/g, "")
    .replace(/@theme\s*\{[\s\S]*?\}/g, "");
}

function extractRustRawConst(rustSource: string, constName: string): string {
  const re = new RegExp(`${constName}:\\s*&str\\s*=\\s*r#"([\\s\\S]*?)"#;`);
  const match = rustSource.match(re);
  if (!match) {
    throw new Error(`Unable to extract raw Rust string constant ${constName}`);
  }
  return match[1];
}

function extractRustStringSliceConst(rustSource: string, constName: string): string[] {
  const re = new RegExp(`${constName}:\\s*&\\[&str\\]\\s*=\\s*&\\[([\\s\\S]*?)\\];`);
  const match = rustSource.match(re);
  if (!match) {
    throw new Error(`Unable to extract Rust string slice constant ${constName}`);
  }
  return Array.from(match[1].matchAll(/"([^"]+)"/g), (m) => m[1]);
}

afterEach(() => {
  document.head.innerHTML = "";
  document.body.innerHTML = "";
  document.documentElement.removeAttribute("data-platform");
  document.documentElement.className = "";
});

describe("GitHub #5: Linux WebKitGTK mixed CJK/ASCII typography fix", () => {
  it("disables text-autospace, fractional letter-spacing, kerning, ligatures, and subpixel sizes on Linux in both dark and light themes", () => {
    const rawCss = readUtf8(APP_CSS_PATH);
    const styleEl = document.createElement("style");
    styleEl.textContent = sanitizeCssForJsdom(rawCss);
    document.head.appendChild(styleEl);

    document.body.innerHTML = `
      <div id="root">
        <h1 class="lindo-topic-headline">115 没有 vip 能干啥</h1>
        <div class="lindo-feed-title">123 是朝令夕改</div>
        <article class="lindo-cooked">
          <h2>无VIP不可用</h2>
          <p>115 从一开始就基本是无VIP不可用的状态；123 是朝令夕改根本不考虑用户…</p>
        </article>
        <div class="lindo-cooked lindo-cooked-reply">
          <p>所以我一直也没用过 115</p>
        </div>
      </div>
    `;

    const targets = [
      document.querySelector(".lindo-topic-headline")!,
      document.querySelector(".lindo-feed-title")!,
      document.querySelector("article.lindo-cooked")!,
      document.querySelector("article.lindo-cooked h2")!,
      document.querySelector(".lindo-cooked-reply")!,
    ];

    for (const theme of ["dark", "light"] as const) {
      document.documentElement.dataset.platform = "linux";
      document.documentElement.classList.toggle("dark", theme === "dark");

      const htmlStyle = getComputedStyle(document.documentElement);
      expect(htmlStyle.getPropertyValue("--reading-tracking").trim()).toBe("0");
      expect(htmlStyle.getPropertyValue("--feed-title-tracking").trim()).toBe("0");
      expect(htmlStyle.getPropertyValue("--headline-tracking").trim()).toBe("0");

      for (const el of targets) {
        const cs = getComputedStyle(el);
        expect(cs.letterSpacing).toBe("normal");
        expect(cs.getPropertyValue("text-autospace").trim()).toBe("no-autospace");
        expect(cs.getPropertyValue("font-kerning").trim()).toBe("none");
        expect(cs.getPropertyValue("font-optical-sizing").trim()).toBe("none");
        expect(cs.getPropertyValue("font-variant-ligatures").trim()).toBe("none");
      }
    }

    // Verify integer-pixel rounding rules for Linux cooked reading surfaces in app.css
    expect(rawCss).toMatch(
      /html\[data-platform="linux"\]\s+\.lindo-cooked\s*\{[\s\S]*?round\(nearest,\s*calc\(15px\s*\*\s*var\(--font-scale\)\),\s*1px\)/
    );
    expect(rawCss).toMatch(
      /html\[data-platform="linux"\]\s+\.lindo-cooked-reply\s*\{[\s\S]*?round\(nearest,\s*calc\(14px\s*\*\s*var\(--font-scale\)\),\s*1px\)/
    );

    // Non-regression: macOS / Windows keep normal autospace & reading tracking untouched
    for (const otherPlatform of ["macos", "windows"] as const) {
      document.documentElement.dataset.platform = otherPlatform;
      document.documentElement.classList.add("dark");
      const cookedStyle = getComputedStyle(document.querySelector("article.lindo-cooked")!);
      expect(cookedStyle.getPropertyValue("text-autospace").trim()).toBe("normal");
      expect(cookedStyle.letterSpacing).not.toBe("normal");
    }
  });

  it("synchronously pre-stamps data-platform='linux' in main.tsx before first paint", () => {
    const mainSrc = readUtf8(MAIN_TSX_PATH);
    const stampIdx = mainSrc.indexOf('document.documentElement.dataset.platform = "linux"');
    const mountIdx = mainSrc.indexOf("ReactDOM.createRoot");
    expect(stampIdx).toBeGreaterThan(-1);
    expect(mountIdx).toBeGreaterThan(-1);
    expect(stampIdx).toBeLessThan(mountIdx);
  });
});

describe("GitHub #4: Linux WebKitGTK connect.linux.do 3D flip-card compatibility fix", () => {
  it("flattens .tl3-veto-item 3D transforms, hides red back on passing cards, and shows upright red back on .unmet cards", () => {
    const platformBridgeRs = readUtf8(PLATFORM_BRIDGE_RS_PATH);
    const fixCss = extractRustRawConst(platformBridgeRs, "LINUX_CONNECT_WEBKIT_FIX_CSS");

    // Mount connect.linux.do's original author 3D flip CSS FIRST, then our UserStyleSheet fix AFTER
    const authorStyle = document.createElement("style");
    authorStyle.textContent = `
      .tl3-veto-item { perspective: 900px; position: relative; min-height: 76px; }
      .tl3-veto-inner { transform-style: preserve-3d; transition: transform 0.6s ease; }
      .tl3-veto-item.unmet .tl3-veto-inner { transform: rotateX(180deg); }
      .tl3-veto-front, .tl3-veto-back { backface-visibility: hidden; -webkit-backface-visibility: hidden; }
      .tl3-veto-back { position: absolute; inset: 0; transform: rotateX(180deg); }
    `;
    const userFixStyle = document.createElement("style");
    userFixStyle.textContent = fixCss;
    document.head.append(authorStyle, userFixStyle);

    document.body.innerHTML = `
      <div id="passing" class="tl3-veto-item">
        <div class="tl3-veto-inner">
          <div class="tl3-veto-front">被禁言 0</div>
          <div class="tl3-veto-back">被禁言 0</div>
        </div>
      </div>
      <div id="failing" class="tl3-veto-item unmet">
        <div class="tl3-veto-inner">
          <div class="tl3-veto-front">被封禁 0</div>
          <div class="tl3-veto-back">被封禁 1</div>
        </div>
      </div>
    `;

    // Passing card (0 bans/mutes): upright green front visible, red back removed from render tree
    const passInner = getComputedStyle(document.querySelector("#passing .tl3-veto-inner")!);
    const passFront = getComputedStyle(document.querySelector("#passing .tl3-veto-front")!);
    const passBack = getComputedStyle(document.querySelector("#passing .tl3-veto-back")!);
    expect(passInner.transformStyle).toBe("flat");
    expect(passInner.transform).toBe("none");
    expect(passFront.transform).toBe("none");
    expect(passFront.visibility).toBe("visible");
    expect(passFront.opacity).toBe("1");
    expect(passBack.display).toBe("none");
    expect(passBack.visibility).toBe("hidden");
    expect(passBack.opacity).toBe("0");

    // Failing card (.unmet): front keeps layout height but invisible; red back is upright & visible
    const failInner = getComputedStyle(document.querySelector("#failing .tl3-veto-inner")!);
    const failFront = getComputedStyle(document.querySelector("#failing .tl3-veto-front")!);
    const failBack = getComputedStyle(document.querySelector("#failing .tl3-veto-back")!);
    expect(failInner.transformStyle).toBe("flat");
    expect(failInner.transform).toBe("none");
    expect(failFront.visibility).toBe("hidden");
    expect(failFront.opacity).toBe("0");
    expect(failFront.display).not.toBe("none");
    expect(failBack.transform).toBe("none");
    expect(failBack.visibility).toBe("visible");
    expect(failBack.opacity).toBe("1");
    expect(failBack.display).not.toBe("none");
  });

  it("strictly scopes UserStyleSheet to https://connect.linux.do/* on the browser window only (never bridge/Cloudflare)", () => {
    const platformBridgeRs = readUtf8(PLATFORM_BRIDGE_RS_PATH);
    const allowList = extractRustStringSliceConst(platformBridgeRs, "LINUX_CONNECT_STYLE_ALLOW_LIST");
    expect(allowList).toEqual(["https://connect.linux.do/*"]);
    expect(allowList.some((entry) => entry.includes("cloudflare"))).toBe(false);
    expect(allowList.some((entry) => entry === "https://linux.do/*")).toBe(false);

    const linuxBridgeRs = readUtf8(LINUX_BRIDGE_RS_PATH);
    expect(linuxBridgeRs).toMatch(
      /if\s+!is_bridge_host\s*\{[\s\S]*?UserStyleSheet::new\([\s\S]*?LINUX_CONNECT_WEBKIT_FIX_CSS[\s\S]*?UserContentInjectedFrames::TopFrame[\s\S]*?UserStyleLevel::User[\s\S]*?LINUX_CONNECT_STYLE_ALLOW_LIST/
    );
  });
});
