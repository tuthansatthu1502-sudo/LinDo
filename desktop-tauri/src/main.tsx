import React from "react";
import ReactDOM from "react-dom/client";
import "./styles/app.css";
import { App } from "./App";
import { AppErrorBoundary } from "./components/AppErrorBoundary";
import { DESKTOP_APP_VERSION, installGlobalDiagHooks } from "./lib/diagnostics";

// Pre-stamp `data-platform` synchronously before first paint so platform typography rules
// (such as Linux WebKitGTK autospace/tracking guards) apply from frame 0; `App.tsx` later
// confirms the authoritative platform from Tauri bootstrap.
if (typeof document !== "undefined" && !document.documentElement.dataset.platform) {
  const navPlatform = `${navigator.platform || ""} ${navigator.userAgent || ""}`;
  if (/linux/i.test(navPlatform) && !/android/i.test(navPlatform)) {
    document.documentElement.dataset.platform = "linux";
  } else if (/win/i.test(navPlatform)) {
    document.documentElement.dataset.platform = "windows";
  } else if (/mac/i.test(navPlatform)) {
    document.documentElement.dataset.platform = "macos";
  }
}

installGlobalDiagHooks(DESKTOP_APP_VERSION);
ReactDOM.createRoot(document.getElementById("root") as HTMLElement).render(
  <React.StrictMode>
    <AppErrorBoundary>
      <App />
    </AppErrorBoundary>
  </React.StrictMode>
);
