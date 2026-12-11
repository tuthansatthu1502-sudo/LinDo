import { diagLog, recordDiagBreadcrumb } from "./diagnostics";

let windowFocused = true;
const windowActiveListeners = new Set<(active: boolean) => void>();
let lastNotifiedWindowActive = true;

function computeWindowActive(): boolean {
  const hidden = typeof document !== "undefined" ? Boolean(document.hidden) : false;
  return windowFocused && !hidden;
}

function syncWindowActivityClassAndNotify(): void {
  const hidden = typeof document !== "undefined" ? Boolean(document.hidden) : false;
  const active = windowFocused && !hidden;
  if (typeof document !== "undefined") {
    document.documentElement.classList.toggle("lindo-page-hidden", hidden);
    document.documentElement.classList.toggle("lindo-window-inactive", !active);
  }
  if (active !== lastNotifiedWindowActive) {
    lastNotifiedWindowActive = active;
    for (const cb of windowActiveListeners) {
      try {
        cb(active);
      } catch {
        // isolate subscriber errors
      }
    }
  }
}

export function isWindowActive(): boolean {
  return computeWindowActive();
}

export function setWindowFocusedState(focused: boolean): void {
  windowFocused = Boolean(focused);
  syncWindowActivityClassAndNotify();
}

export function subscribeWindowActive(cb: (active: boolean) => void): () => void {
  windowActiveListeners.add(cb);
  return () => {
    windowActiveListeners.delete(cb);
  };
}

export function observeScrollActivity(): () => void {
  let idleTimer: ReturnType<typeof setTimeout> | undefined;
  const onScroll = () => {
    if (idleTimer === undefined) document.documentElement.classList.add("lindo-scrolling");
    else clearTimeout(idleTimer);
    idleTimer = setTimeout(() => {
      document.documentElement.classList.remove("lindo-scrolling");
      idleTimer = undefined;
    }, 240);
  };
  const onBlur = () => {
    windowFocused = false;
    syncWindowActivityClassAndNotify();
  };
  const onFocus = () => {
    windowFocused = true;
    syncWindowActivityClassAndNotify();
  };
  const syncVisibility = () => {
    syncWindowActivityClassAndNotify();
  };
  windowFocused = true;
  lastNotifiedWindowActive = computeWindowActive();
  syncWindowActivityClassAndNotify();
  window.addEventListener("scroll", onScroll, { capture: true, passive: true });
  window.addEventListener("blur", onBlur);
  window.addEventListener("focus", onFocus);
  document.addEventListener("visibilitychange", syncVisibility);

  return () => {
    window.removeEventListener("scroll", onScroll, true);
    window.removeEventListener("blur", onBlur);
    window.removeEventListener("focus", onFocus);
    document.removeEventListener("visibilitychange", syncVisibility);
    clearTimeout(idleTimer);
    windowFocused = true;
    lastNotifiedWindowActive = computeWindowActive();
    document.documentElement.classList.remove("lindo-scrolling");
    document.documentElement.classList.remove("lindo-page-hidden");
    document.documentElement.classList.remove("lindo-window-inactive");
  };
}

export function measureDisplayRefresh(): () => void {
  let frame = 0;
  const timer = setTimeout(() => {
    if (document.hidden) return;
    const samples: number[] = [];
    const probe = (ts: number) => {
      samples.push(ts);
      if (samples.length < 38) {
        frame = requestAnimationFrame(probe);
        return;
      }
      const deltas: number[] = [];
      for (let i = 1; i < samples.length; i++) {
        const dt = samples[i] - samples[i - 1];
        if (dt > 1 && dt < 100) deltas.push(dt);
      }
      if (deltas.length >= 10) {
        deltas.sort((a, b) => a - b);
        const med = deltas[Math.floor(deltas.length / 2)];
        const p90 = deltas[Math.floor(deltas.length * 0.9)];
        const fps = 1000 / med;
        const summary = `渲染刷新率实测 ~${fps.toFixed(1)}Hz (中位 ${med.toFixed(2)}ms · P90 ${p90.toFixed(2)}ms)`;
        recordDiagBreadcrumb("Display", `refresh=~${fps.toFixed(1)}Hz`);
        if (fps < 45) {
          diagLog("WARN", "SYSTEM", "DisplayRefresh", summary);
        } else {
          diagLog("INFO", "SYSTEM", "DisplayRefresh", summary);
        }
      }
    };
    frame = requestAnimationFrame(probe);
  }, 1600);
  return () => {
    clearTimeout(timer);
    cancelAnimationFrame(frame);
  };
}
