/**
 * Viewport-aware, zero-jank rich-content decorator for `.lindo-cooked` containers:
 * - Lazy syntax highlighting (`highlight.js/lib/core` subset) only when `<pre><code>` enters viewport
 * - Lazy KaTeX math rendering only when `.math` / `.discourse-math` exists
 * - Lazy Mermaid diagram rendering only when `code.lang-mermaid` / `pre.mermaid` exists
 * - Same-origin `<video>` / `<audio>` media bridging for authenticated `linux.do` uploads
 */
import {
  fetchForumMediaBlobUrl,
  getCachedForumMediaBlobUrl,
  needsSameOriginMediaBridge,
} from "./forumMedia";

let codeModPromise: Promise<typeof import("./richCodeHighlight")> | null = null;
let mathMermaidModPromise: Promise<typeof import("./richMathMermaid")> | null = null;

function getCodeHighlightModule() {
  if (!codeModPromise) {
    codeModPromise = import("./richCodeHighlight");
  }
  return codeModPromise;
}

function getMathMermaidModule() {
  if (!mathMermaidModPromise) {
    mathMermaidModPromise = import("./richMathMermaid");
  }
  return mathMermaidModPromise;
}

function scheduleIdle(fn: () => void): () => void {
  if (typeof window !== "undefined" && "requestIdleCallback" in window) {
    const id = (window as any).requestIdleCallback(fn, { timeout: 220 });
    return () => (window as any).cancelIdleCallback?.(id);
  }
  const id = setTimeout(fn, 16);
  return () => clearTimeout(id);
}

function hydrateMediaElement(mediaEl: HTMLMediaElement): () => void {
  if (mediaEl.dataset.lindoMediaHydrated === "1") return () => {};
  mediaEl.dataset.lindoMediaHydrated = "1";

  const posterAttr = mediaEl.getAttribute("data-lindo-poster-src");
  if (posterAttr && mediaEl instanceof HTMLVideoElement && needsSameOriginMediaBridge(posterAttr)) {
    void fetchForumMediaBlobUrl(posterAttr).then((blobUrl) => {
      if (blobUrl && mediaEl.isConnected) {
        mediaEl.poster = blobUrl;
        mediaEl.removeAttribute("data-lindo-poster-src");
      }
    });
  }

  const srcAttr = mediaEl.getAttribute("data-lindo-media-src");
  const sources = Array.from(
    mediaEl.querySelectorAll<HTMLSourceElement>("source[data-lindo-media-src]")
  );
  const hasBridgedSrc = Boolean(
    (srcAttr && needsSameOriginMediaBridge(srcAttr)) ||
      sources.some((s) => needsSameOriginMediaBridge(s.getAttribute("data-lindo-media-src")))
  );
  if (!hasBridgedSrc) return () => {};

  const applyMediaBlobs = async (autoPlay: boolean): Promise<boolean> => {
    if (mediaEl.dataset.lindoMediaLoaded === "1") return true;
    if (mediaEl.dataset.lindoMediaLoading === "1") return false;
    mediaEl.dataset.lindoMediaLoading = "1";
    let loadedAny = false;
    try {
      if (srcAttr && needsSameOriginMediaBridge(srcAttr)) {
        const blobUrl = await fetchForumMediaBlobUrl(srcAttr);
        if (blobUrl && mediaEl.isConnected) {
          mediaEl.src = blobUrl;
          mediaEl.removeAttribute("data-lindo-media-src");
          loadedAny = true;
        }
      }
      if (sources.length > 0) {
        const results = await Promise.all(
          sources.map(async (sourceEl) => {
            const raw = sourceEl.getAttribute("data-lindo-media-src");
            if (!raw || !needsSameOriginMediaBridge(raw)) return false;
            const blobUrl = await fetchForumMediaBlobUrl(raw);
            if (blobUrl && sourceEl.isConnected) {
              sourceEl.src = blobUrl;
              sourceEl.removeAttribute("data-lindo-media-src");
              return true;
            }
            return false;
          })
        );
        if (results.some(Boolean)) loadedAny = true;
      }
      if (loadedAny && mediaEl.isConnected) {
        mediaEl.dataset.lindoMediaLoaded = "1";
        try {
          mediaEl.load();
          if (autoPlay) void mediaEl.play().catch(() => {});
        } catch {
          // ignore media load errors in headless environments
        }
      }
      return loadedAny;
    } finally {
      delete mediaEl.dataset.lindoMediaLoading;
    }
  };

  // If every bridged source is already cached in RAM, attach immediately at zero network/CPU cost.
  const allCached =
    (!srcAttr || !needsSameOriginMediaBridge(srcAttr) || Boolean(getCachedForumMediaBlobUrl(srcAttr))) &&
    sources.every((s) => {
      const raw = s.getAttribute("data-lindo-media-src");
      return !raw || !needsSameOriginMediaBridge(raw) || Boolean(getCachedForumMediaBlobUrl(raw));
    });
  if (allCached) {
    void applyMediaBlobs(false);
    return () => {};
  }

  // Defer downloading full same-origin <video>/<audio> binaries until the user actually clicks to play,
  // avoiding multi-tens-of-MB base64/Blob spikes while casually scrolling past media posts.
  mediaEl.setAttribute("preload", "none");
  const isVideo = mediaEl.tagName === "VIDEO";
  const label = isVideo ? "点击加载并播放视频" : "点击加载并播放音频";
  if (!mediaEl.getAttribute("title")) {
    mediaEl.setAttribute("title", label);
  }

  let triggerBtn: HTMLButtonElement | null = null;
  if (mediaEl.parentElement && !mediaEl.nextElementSibling?.classList.contains("lindo-media-load-btn")) {
    triggerBtn = document.createElement("button");
    triggerBtn.type = "button";
    triggerBtn.className = "lindo-media-load-btn";
    triggerBtn.textContent = label;
    mediaEl.insertAdjacentElement("afterend", triggerBtn);
  }

  const onUserActivate = (ev: Event) => {
    if (mediaEl.dataset.lindoMediaLoaded === "1") return;
    ev.stopPropagation();
    if (triggerBtn) {
      triggerBtn.disabled = true;
      triggerBtn.textContent = isVideo ? "正在加载视频…" : "正在加载音频…";
    }
    void applyMediaBlobs(true).then((ok) => {
      if (ok) {
        triggerBtn?.remove();
        triggerBtn = null;
        mediaEl.removeEventListener("pointerdown", onUserActivate);
        mediaEl.removeEventListener("play", onUserActivate);
      } else if (triggerBtn && triggerBtn.isConnected) {
        triggerBtn.disabled = false;
        triggerBtn.textContent = isVideo
          ? "视频体积过大或加载失败 · 点击重试"
          : "音频加载失败 · 点击重试";
      }
    });
  };

  mediaEl.addEventListener("pointerdown", onUserActivate);
  mediaEl.addEventListener("play", onUserActivate);
  triggerBtn?.addEventListener("click", onUserActivate);

  return () => {
    mediaEl.removeEventListener("pointerdown", onUserActivate);
    mediaEl.removeEventListener("play", onUserActivate);
    if (triggerBtn) {
      triggerBtn.removeEventListener("click", onUserActivate);
      triggerBtn.remove();
      triggerBtn = null;
    }
  };
}

function decorateElement(target: HTMLElement, cleanupBag: Array<() => void>): void {
  if (!target.isConnected) return;
  const role = target.dataset.lindoRichRole;
  if (role === "code") {
    void getCodeHighlightModule().then(({ highlightCodeElement }) => {
      if (target.isConnected) highlightCodeElement(target);
    });
  } else if (role === "math") {
    void getMathMermaidModule().then(({ renderMathElement }) => {
      if (target.isConnected) void renderMathElement(target);
    });
  } else if (role === "mermaid") {
    void getMathMermaidModule().then(({ renderMermaidBlock }) => {
      if (target.isConnected) void renderMermaidBlock(target);
    });
  } else if (role === "media") {
    cleanupBag.push(hydrateMediaElement(target as HTMLMediaElement));
  }
}

/**
 * Attaches lazy rich-content decoration (syntax highlighting, KaTeX, Mermaid, video/audio bridge)
 * to a `.lindo-cooked` DOM container. Uses IntersectionObserver + idle scheduling for zero 144Hz jank.
 */
export function observeCookedRichContent(container: HTMLElement | null): () => void {
  if (!container) return () => {};

  const targets: HTMLElement[] = [];

  // 1. Mermaid blocks (must be identified BEFORE syntax highlighter touches `pre > code`)
  container.querySelectorAll<HTMLElement>("pre.mermaid, pre > code.lang-mermaid, pre > code.language-mermaid").forEach((el) => {
    const pre = el.tagName === "PRE" ? el : (el.parentElement as HTMLElement | null);
    if (!pre || pre.dataset.lindoMermaid === "1") return;
    pre.dataset.lindoRichRole = "mermaid";
    const childCode = pre.querySelector<HTMLElement>("code");
    if (childCode) childCode.dataset.lindoHljs = "1";
    targets.push(pre);
  });

  // 2. Code blocks (`pre > code`)
  container.querySelectorAll<HTMLElement>("pre > code").forEach((codeEl) => {
    if (codeEl.dataset.lindoHljs === "1") return;
    if (codeEl.parentElement?.dataset.lindoRichRole === "mermaid") return;
    codeEl.dataset.lindoRichRole = "code";
    targets.push(codeEl);
  });

  // 3. Math blocks & inline math (`.math`, `.discourse-math`)
  container.querySelectorAll<HTMLElement>(".math, .discourse-math").forEach((mathEl) => {
    if (mathEl.dataset.lindoMath === "1") return;
    mathEl.dataset.lindoRichRole = "math";
    targets.push(mathEl);
  });

  // 4. Same-origin authenticated `<video>` / `<audio>`
  container.querySelectorAll<HTMLMediaElement>("video, audio").forEach((mediaEl) => {
    if (mediaEl.dataset.lindoMediaHydrated === "1") return;
    if (
      mediaEl.hasAttribute("data-lindo-media-src") ||
      mediaEl.hasAttribute("data-lindo-poster-src") ||
      Boolean(mediaEl.querySelector("source[data-lindo-media-src]"))
    ) {
      mediaEl.dataset.lindoRichRole = "media";
      targets.push(mediaEl);
    }
  });

  if (targets.length === 0) return () => {};

  const cancelIdleFns: Array<() => void> = [];
  const cleanupFns: Array<() => void> = [];
  let observer: IntersectionObserver | null = null;

  if (typeof IntersectionObserver !== "undefined") {
    observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (!entry.isIntersecting) continue;
          const el = entry.target as HTMLElement;
          observer?.unobserve(el);
          cancelIdleFns.push(scheduleIdle(() => decorateElement(el, cleanupFns)));
        }
      },
      { rootMargin: "320px 0px" }
    );
    for (const t of targets) {
      observer.observe(t);
    }
  } else {
    for (const t of targets) {
      cancelIdleFns.push(scheduleIdle(() => decorateElement(t, cleanupFns)));
    }
  }

  return () => {
    observer?.disconnect();
    for (const cancel of cancelIdleFns) cancel();
    for (const cleanup of cleanupFns) cleanup();
  };
}
