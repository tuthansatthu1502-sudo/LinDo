import React, { createContext, useContext } from "react";
import type { ThemeStylePref } from "./types";

export interface UiVisualMode {
  themeStyle: ThemeStylePref;
  lightweight: boolean;
  /** User's explicit 佬友定制 toggle value (persisted independently). */
  hideMascotPref: boolean;
  /** Effective mascot suppression: true when user enabled hideMascot OR lightweight theme is active. */
  hideMascot: boolean;
  /** Effective UI & avatar animation allowance: false when disabled by user OR lightweight theme is active. */
  enableAnimations: boolean;
}

export function normalizeThemeStyle(raw?: string | null): ThemeStylePref {
  return raw?.trim().toLowerCase() === "lightweight" ? "lightweight" : "standard";
}

export function resolveUiVisualMode(
  themeStyleRaw?: string | null,
  hideMascotPref?: boolean,
  enableAnimationsPref = true
): UiVisualMode {
  const themeStyle = normalizeThemeStyle(themeStyleRaw);
  const lightweight = themeStyle === "lightweight";
  const pref = Boolean(hideMascotPref);
  return {
    themeStyle,
    lightweight,
    hideMascotPref: pref,
    hideMascot: pref || lightweight,
    enableAnimations: !lightweight && enableAnimationsPref !== false,
  };
}

const DEFAULT_UI_VISUAL_MODE: UiVisualMode = {
  themeStyle: "standard",
  lightweight: false,
  hideMascotPref: false,
  hideMascot: false,
  enableAnimations: true,
};

export const UiVisualModeContext = createContext<UiVisualMode>(DEFAULT_UI_VISUAL_MODE);

export function useUiVisualMode(): UiVisualMode {
  return useContext(UiVisualModeContext);
}

export const UiVisualModeProvider: React.FC<{
  value: UiVisualMode;
  children?: React.ReactNode;
}> = ({ value, children }) =>
  React.createElement(UiVisualModeContext.Provider, { value }, children);

export const DesktopAppIconContext = createContext<string>("classic_amber");

export function useDesktopAppIcon(): string {
  return useContext(DesktopAppIconContext);
}

export const DesktopAppIconProvider: React.FC<{
  value: string;
  children?: React.ReactNode;
}> = ({ value, children }) =>
  React.createElement(DesktopAppIconContext.Provider, { value }, children);
