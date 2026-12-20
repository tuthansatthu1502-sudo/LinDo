export type DesktopIconBackgroundId =
  | "system"
  | "white"
  | "black"
  | "amber"
  | "blue"
  | "green";

export type DesktopIconArtworkId =
  | "happy"
  | "classic"
  | "wink"
  | "surprised"
  | "sleepy"
  | "official"
  | "code"
  | "feather"
  | "bolt"
  | "chat";

export interface DesktopIconBackgroundSpec {
  id: DesktopIconBackgroundId;
  label: string;
  color: string;
}

export interface DesktopIconArtworkSpec {
  id: DesktopIconArtworkId;
  label: string;
  description: string;
  baseUrl: string;
  expressionUrl?: string;
  isMascot: boolean;
  preferredBackground: DesktopIconBackgroundId;
  backgrounds: readonly DesktopIconBackgroundId[];
}

export const DEFAULT_DESKTOP_APP_ICON = "classic_amber";

export const DESKTOP_ICON_BACKGROUNDS: Record<
  DesktopIconBackgroundId,
  DesktopIconBackgroundSpec
> = {
  system: { id: "system", label: "跟随系统", color: "#FFFFFF" },
  white: { id: "white", label: "白底", color: "#FFFFFF" },
  black: { id: "black", label: "黑底", color: "#121212" },
  amber: { id: "amber", label: "经典金底", color: "#F6B73C" },
  blue: { id: "blue", label: "经典蓝底", color: "#1677FF" },
  green: { id: "green", label: "经典绿底", color: "#07C160" },
};

const STANDARD_BACKGROUNDS: readonly DesktopIconBackgroundId[] = [
  "system",
  "white",
  "black",
];

export const DESKTOP_ICON_ARTWORKS: readonly DesktopIconArtworkSpec[] = [
  {
    id: "happy",
    label: "开心",
    description: "零度娘（开心）",
    baseUrl: "/brand/lindo-mark.svg",
    expressionUrl: "/brand/expressions/happy.svg",
    isMascot: true,
    preferredBackground: "white",
    backgrounds: STANDARD_BACKGROUNDS,
  },
  {
    id: "classic",
    label: "经典",
    description: "零度娘（经典）",
    baseUrl: "/brand/lindo-mark.svg",
    isMascot: true,
    preferredBackground: "amber",
    backgrounds: ["system", "white", "black", "amber"],
  },
  {
    id: "wink",
    label: "眨眼",
    description: "零度娘（眨眼）",
    baseUrl: "/brand/lindo-mark.svg",
    expressionUrl: "/brand/expressions/wink.svg",
    isMascot: true,
    preferredBackground: "white",
    backgrounds: STANDARD_BACKGROUNDS,
  },
  {
    id: "surprised",
    label: "惊讶",
    description: "零度娘（惊讶）",
    baseUrl: "/brand/lindo-mark.svg",
    expressionUrl: "/brand/expressions/surprised.svg",
    isMascot: true,
    preferredBackground: "white",
    backgrounds: STANDARD_BACKGROUNDS,
  },
  {
    id: "sleepy",
    label: "困困",
    description: "零度娘（困困）",
    baseUrl: "/brand/lindo-mark.svg",
    expressionUrl: "/brand/expressions/sleepy.svg",
    isMascot: true,
    preferredBackground: "white",
    backgrounds: STANDARD_BACKGROUNDS,
  },
  {
    id: "official",
    label: "LINUX DO",
    description: "LINUX DO 标志",
    baseUrl: "/brand/linuxdo-mark.svg",
    isMascot: false,
    preferredBackground: "white",
    backgrounds: STANDARD_BACKGROUNDS,
  },
  {
    id: "code",
    label: "代码",
    description: "代码 图标",
    baseUrl: "/brand/icons/code.svg",
    isMascot: false,
    preferredBackground: "white",
    backgrounds: STANDARD_BACKGROUNDS,
  },
  {
    id: "feather",
    label: "飞羽",
    description: "飞羽 图标",
    baseUrl: "/brand/icons/feather.svg",
    isMascot: false,
    preferredBackground: "white",
    backgrounds: STANDARD_BACKGROUNDS,
  },
  {
    id: "bolt",
    label: "闪讯",
    description: "闪讯 图标",
    baseUrl: "/brand/icons/bolt.svg",
    isMascot: false,
    preferredBackground: "blue",
    backgrounds: ["blue", "system", "white", "black"],
  },
  {
    id: "chat",
    label: "气泡",
    description: "气泡 图标",
    baseUrl: "/brand/icons/chat.svg",
    isMascot: false,
    preferredBackground: "green",
    backgrounds: ["green", "system", "white", "black"],
  },
];

const ARTWORK_BY_ID = new Map<DesktopIconArtworkId, DesktopIconArtworkSpec>(
  DESKTOP_ICON_ARTWORKS.map((item) => [item.id, item])
);

export const VALID_DESKTOP_APP_ICONS: readonly string[] =
  DESKTOP_ICON_ARTWORKS.flatMap((art) =>
    art.backgrounds.map((bg) => `${art.id}_${bg}`)
  );

const VALID_DESKTOP_APP_ICON_SET = new Set<string>(VALID_DESKTOP_APP_ICONS);

export function normalizeDesktopAppIcon(raw?: string | null): string {
  const clean = raw?.trim().toLowerCase() ?? "";
  return VALID_DESKTOP_APP_ICON_SET.has(clean)
    ? clean
    : DEFAULT_DESKTOP_APP_ICON;
}

export function parseDesktopAppIcon(raw?: string | null): {
  key: string;
  artwork: DesktopIconArtworkSpec;
  background: DesktopIconBackgroundId;
} {
  const key = normalizeDesktopAppIcon(raw);
  const idx = key.indexOf("_");
  const artId = (idx > 0 ? key.slice(0, idx) : "classic") as DesktopIconArtworkId;
  const bgId = (
    idx > 0 ? key.slice(idx + 1) : "amber"
  ) as DesktopIconBackgroundId;
  const artwork = ARTWORK_BY_ID.get(artId) ?? DESKTOP_ICON_ARTWORKS[1];
  const background = artwork.backgrounds.includes(bgId)
    ? bgId
    : artwork.preferredBackground;
  return {
    key: `${artwork.id}_${background}`,
    artwork,
    background,
  };
}

export function resolveDesktopIconBackgroundHex(
  bgId: DesktopIconBackgroundId,
  systemDark: boolean
): string {
  if (bgId === "system") {
    return systemDark
      ? DESKTOP_ICON_BACKGROUNDS.black.color
      : DESKTOP_ICON_BACKGROUNDS.white.color;
  }
  return DESKTOP_ICON_BACKGROUNDS[bgId].color;
}

export function resolveDisplayedDesktopArtwork(
  artwork: DesktopIconArtworkSpec,
  hideMascot: boolean
): DesktopIconArtworkSpec {
  if (hideMascot && artwork.isMascot) {
    return ARTWORK_BY_ID.get("official")!;
  }
  return artwork;
}

const imageLoadCache = new Map<string, Promise<HTMLImageElement>>();

function loadSvgImage(url: string): Promise<HTMLImageElement> {
  const cached = imageLoadCache.get(url);
  if (cached) return cached;
  const promise = new Promise<HTMLImageElement>((resolve, reject) => {
    const img = new Image();
    img.decoding = "async";
    img.crossOrigin = "anonymous";
    img.onload = () => resolve(img);
    img.onerror = () => {
      imageLoadCache.delete(url);
      reject(new Error(`加载图标资源失败: ${url}`));
    };
    img.src = url;
  });
  imageLoadCache.set(url, promise);
  return promise;
}

function drawRoundedRectPath(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  const clampedR = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + clampedR, y);
  ctx.arcTo(x + w, y, x + w, y + h, clampedR);
  ctx.arcTo(x + w, y + h, x, y + h, clampedR);
  ctx.arcTo(x, y + h, x, y, clampedR);
  ctx.arcTo(x, y, x + w, y, clampedR);
  ctx.closePath();
}

export async function renderDesktopAppIconPngBase64(
  key: string,
  opts: { systemDark: boolean; platform?: "macos" | "windows" | "linux" }
): Promise<string> {
  if (typeof document === "undefined") {
    throw new Error("当前环境不支持画布渲染图标");
  }
  const canvas = document.createElement("canvas");
  canvas.width = 512;
  canvas.height = 512;
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    throw new Error("无法创建 2D 图标渲染上下文");
  }

  const parsed = parseDesktopAppIcon(key);
  const bgHex = resolveDesktopIconBackgroundHex(
    parsed.background,
    opts.systemDark
  );
  const isMacos = (opts.platform ?? "macos") === "macos";

  // macOS Dock icon follows HIG ~82.4% squircle with subtle ambient shadow; Windows/Linux fill closer to edge.
  const box = isMacos
    ? { x: 45, y: 45, w: 422, h: 422, r: 95, artPad: 41 }
    : { x: 20, y: 20, w: 472, h: 472, r: 108, artPad: 44 };

  ctx.clearRect(0, 0, 512, 512);
  ctx.save();
  if (isMacos) {
    ctx.shadowColor = "rgba(0, 0, 0, 0.22)";
    ctx.shadowBlur = 16;
    ctx.shadowOffsetX = 0;
    ctx.shadowOffsetY = 6;
  }
  drawRoundedRectPath(ctx, box.x, box.y, box.w, box.h, box.r);
  ctx.fillStyle = bgHex;
  ctx.fill();
  ctx.restore();

  ctx.save();
  drawRoundedRectPath(ctx, box.x, box.y, box.w, box.h, box.r);
  ctx.clip();

  const artX = box.x + box.artPad;
  const artY = box.y + box.artPad - (isMacos ? 2 : 0);
  const artSize = box.w - box.artPad * 2;
  const baseImg = await loadSvgImage(parsed.artwork.baseUrl);
  ctx.drawImage(baseImg, artX, artY, artSize, artSize);
  if (parsed.artwork.expressionUrl) {
    const expImg = await loadSvgImage(parsed.artwork.expressionUrl);
    ctx.drawImage(expImg, artX, artY, artSize, artSize);
  }
  ctx.restore();

  ctx.save();
  drawRoundedRectPath(ctx, box.x, box.y, box.w, box.h, box.r);
  const isDarkTile = bgHex.toUpperCase() === "#121212";
  ctx.strokeStyle = isDarkTile
    ? "rgba(255, 255, 255, 0.12)"
    : "rgba(0, 0, 0, 0.10)";
  ctx.lineWidth = 1.5;
  ctx.stroke();
  ctx.restore();

  const dataUrl = canvas.toDataURL("image/png");
  const idx = dataUrl.indexOf("base64,");
  if (idx < 0) {
    throw new Error("编码 PNG 图标数据失败");
  }
  return dataUrl.slice(idx + "base64,".length);
}
