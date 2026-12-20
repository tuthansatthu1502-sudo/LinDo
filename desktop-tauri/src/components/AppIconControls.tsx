import React from "react";
import {
  DESKTOP_ICON_ARTWORKS,
  DESKTOP_ICON_BACKGROUNDS,
  parseDesktopAppIcon,
  resolveDesktopIconBackgroundHex,
  resolveDisplayedDesktopArtwork,
  type DesktopIconArtworkSpec,
} from "../lib/appIcons";
import { useUiVisualMode } from "../lib/uiVisualMode";

export const AppIconArtworkImg: React.FC<{
  artwork: DesktopIconArtworkSpec;
  sizePx: number;
  alt?: string;
  className?: string;
  style?: React.CSSProperties;
  respectHideMascot?: boolean;
}> = ({
  artwork,
  sizePx,
  alt,
  className = "",
  style,
  respectHideMascot = true,
}) => {
  const { hideMascot } = useUiVisualMode();
  const effective = respectHideMascot
    ? resolveDisplayedDesktopArtwork(artwork, hideMascot)
    : artwork;
  const label = alt ?? effective.description;

  if (!effective.expressionUrl) {
    return (
      <img
        src={effective.baseUrl}
        width={sizePx}
        height={sizePx}
        alt={label}
        draggable={false}
        className={`inline-block shrink-0 select-none object-contain pointer-events-none ${className}`}
        style={{ width: sizePx, height: sizePx, ...style }}
      />
    );
  }

  return (
    <span
      className={`relative inline-block shrink-0 select-none pointer-events-none ${className}`}
      style={{ width: sizePx, height: sizePx, ...style }}
    >
      <img
        src={effective.baseUrl}
        width={sizePx}
        height={sizePx}
        alt={label}
        draggable={false}
        className="h-full w-full object-contain"
      />
      <img
        src={effective.expressionUrl}
        width={sizePx}
        height={sizePx}
        alt=""
        draggable={false}
        className="pointer-events-none absolute inset-0 h-full w-full object-contain"
      />
    </span>
  );
};

export const AppIconTile: React.FC<{
  iconKey?: string | null;
  systemDark: boolean;
  sizePx?: number;
  respectHideMascot?: boolean;
  className?: string;
}> = ({
  iconKey,
  systemDark,
  sizePx = 28,
  respectHideMascot = true,
  className = "",
}) => {
  const { hideMascot, lightweight } = useUiVisualMode();
  const parsed = parseDesktopAppIcon(iconKey);
  const effective = respectHideMascot
    ? resolveDisplayedDesktopArtwork(parsed.artwork, hideMascot)
    : parsed.artwork;
  const bg = lightweight
    ? "var(--subtle-surface)"
    : resolveDesktopIconBackgroundHex(parsed.background, systemDark);
  const isDarkTile = !lightweight && bg.toUpperCase() === "#121212";
  const paddingPx = Math.max(2, Math.round(sizePx * 0.12));
  const innerSize = Math.max(12, sizePx - paddingPx * 2);

  return (
    <span
      className={`inline-flex shrink-0 items-center justify-center overflow-hidden ${
        lightweight ? "" : "rounded-[25%]"
      } ${className}`}
      style={{
        width: sizePx,
        height: sizePx,
        padding: paddingPx,
        backgroundColor: bg,
        border: lightweight
          ? "0.5px solid var(--hairline)"
          : isDarkTile
            ? "0.5px solid rgba(255, 255, 255, 0.16)"
            : "0.5px solid rgba(0, 0, 0, 0.12)",
      }}
    >
      <AppIconArtworkImg
        artwork={effective}
        sizePx={innerSize}
        alt={effective.description}
        respectHideMascot={respectHideMascot}
      />
    </span>
  );
};

export const AppIconPickerPanel: React.FC<{
  selectedKey?: string | null;
  systemDark: boolean;
  onSelect: (nextIconKey: string) => void;
  appliedKey?: string | null;
  errorMessage?: string | null;
}> = ({ selectedKey, systemDark, onSelect, appliedKey, errorMessage }) => {
  const parsed = parseDesktopAppIcon(selectedKey);

  return (
    <div className="space-y-3.5 pt-0.5">
      <div>
        <div
          className="mb-2 text-[12px] font-semibold"
          style={{ color: "var(--ink-secondary)" }}
        >
          图案
        </div>
        <div
          role="radiogroup"
          aria-label="选择应用图标图案"
          className="grid grid-cols-5 gap-2"
        >
          {DESKTOP_ICON_ARTWORKS.map((artwork) => {
            const isSelected = parsed.artwork.id === artwork.id;
            const targetBg = isSelected
              ? parsed.background
              : artwork.id === "bolt" || artwork.id === "chat"
                ? artwork.preferredBackground
                : artwork.backgrounds.includes(parsed.background)
                  ? parsed.background
                  : artwork.preferredBackground;
            const choiceKey = `${artwork.id}_${targetBg}`;

            return (
              <button
                key={artwork.id}
                type="button"
                role="radio"
                aria-checked={isSelected}
                aria-label={artwork.label}
                onClick={() => onSelect(choiceKey)}
                className="lindo-interactive flex flex-col items-center gap-1.5 rounded-[12px] px-1.5 py-2 text-center transition-colors"
                style={{
                  backgroundColor: isSelected ? "var(--tonal-pill)" : "transparent",
                }}
              >
                <span
                  className="inline-flex rounded-[15px] p-[3px]"
                  style={{
                    border: isSelected
                      ? "1.5px solid var(--accent)"
                      : "1.5px solid transparent",
                  }}
                >
                  <AppIconTile
                    iconKey={choiceKey}
                    systemDark={systemDark}
                    sizePx={46}
                    respectHideMascot={false}
                  />
                </span>
                <span
                  className="max-w-full truncate text-[11.5px] leading-tight"
                  style={{
                    color: isSelected ? "var(--ink-primary)" : "var(--ink-secondary)",
                    fontWeight: isSelected ? 600 : 400,
                  }}
                >
                  {artwork.label}
                </span>
              </button>
            );
          })}
        </div>
      </div>

      <div>
        <div
          className="mb-2 text-[12px] font-semibold"
          style={{ color: "var(--ink-secondary)" }}
        >
          底色
        </div>
        <div
          role="radiogroup"
          aria-label="选择应用图标底色"
          className="flex flex-wrap items-center gap-2"
        >
          {parsed.artwork.backgrounds.map((bgId) => {
            const bgSpec = DESKTOP_ICON_BACKGROUNDS[bgId];
            const isSelected = parsed.background === bgId;
            const swatchHex = resolveDesktopIconBackgroundHex(bgId, systemDark);
            return (
              <button
                key={bgId}
                type="button"
                role="radio"
                aria-checked={isSelected}
                onClick={() => onSelect(`${parsed.artwork.id}_${bgId}`)}
                className="lindo-interactive flex items-center gap-2 rounded-full px-2.5 py-1.5 text-[12px] transition-colors"
                style={{
                  backgroundColor: isSelected
                    ? "var(--tonal-pill)"
                    : "var(--subtle-surface)",
                  color: isSelected ? "var(--ink-primary)" : "var(--ink-secondary)",
                  fontWeight: isSelected ? 600 : 400,
                  border: isSelected
                    ? "1px solid var(--accent)"
                    : "0.5px solid var(--hairline)",
                }}
              >
                <span
                  className="h-[16px] w-[16px] shrink-0 rounded-full"
                  style={{
                    backgroundColor: swatchHex,
                    border: "1px solid rgba(128, 128, 128, 0.38)",
                  }}
                />
                <span>{bgSpec.label}</span>
              </button>
            );
          })}
        </div>
      </div>

      {errorMessage ? (
        <div className="text-[12px]" style={{ color: "var(--danger, #e5484d)" }}>
          {errorMessage}
        </div>
      ) : appliedKey === parsed.key ? (
        <div className="text-[12px] font-medium" style={{ color: "var(--accent)" }}>
          ✓ 已应用新图标
        </div>
      ) : null}
    </div>
  );
};
