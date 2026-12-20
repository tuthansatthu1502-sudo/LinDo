const SHORTCODE_TO_UNICODE: Record<string, string> = {
  distorted_face: "🫠",
  tada: "🎉",
  rocket: "🚀",
  fire: "🔥",
  eyes: "👀",
  thinking: "🤔",
  saluting_face: "🫡",
  partying_face: "🥳",
  "100": "💯",
  heart: "❤️",
  pray: "🙏",
  "+1": "👍",
  thumbsup: "👍",
  "-1": "👎",
  thumbsdown: "👎",
  smile: "😄",
  grinning: "😀",
  joy: "😂",
  rofl: "🤣",
  laughing: "😆",
  satisfied: "😆",
  rolling_on_the_floor_laughing: "🤣",
  kissing_heart: "😘",
  kissing_face_with_closed_eyes: "😚",
  kissing_closed_eyes: "😚",
  kissing_face_with_smiling_eyes: "😙",
  kissing_smiling_eyes: "😙",
  kissing: "😗",
  grin: "😁",
  smiley: "😃",
  wink: "😉",
  slightly_smiling_face: "🙂",
  upside_down_face: "🙃",
  flushed: "😳",
  cry: "😢",
  sneezing_face: "🤧",
  thinking_face: "🤔",
  hugging_face: "🤗",
  melting_face: "🫠",
  red_heart: "❤️",
  broken_heart: "💔",
  wave: "👋",
  ok_hand: "👌",
  thumbs_up: "👍",
  thumbs_down: "👎",
  blush: "😊",
  heart_eyes: "😍",
  sunglasses: "😎",
  clap: "👏",
  confetti_ball: "🎉",
  hugs: "🤗",
  sob: "😭",
  sweat_smile: "😅",
  handshake: "🤝",
  sparkles: "✨",
  bulb: "💡",
  warning: "⚠️",
  white_check_mark: "✅",
  x: "❌",
  raised_hands: "🙌",
  muscle: "💪",
  dart: "🎯",
  brain: "🧠",
  zap: "⚡",
  whale: "🐳",
  penguin: "🐧",
  open_mouth: "😮",
};

const toneBases = new Set(["👍", "👎", "👏", "🙏", "👌", "💪", "👋", "🙌", "🤝"]);

export function unicodeForShortcode(code: string): string | undefined {
  const key = code.toLowerCase();
  const tone = /:t([2-6])$/.exec(key);
  const name = tone ? key.slice(0, tone.index) : key;
  if (!Object.prototype.hasOwnProperty.call(SHORTCODE_TO_UNICODE, name)) return undefined;
  const base = SHORTCODE_TO_UNICODE[name];
  if (!tone) return base;
  return toneBases.has(base) ? base + String.fromCodePoint(0x1f3fb + Number(tone[1]) - 2) : undefined;
}

// Render chat text only. Keep code, escaped shortcodes and URL targets intact.
const chatEmojiPattern = /```[\s\S]*?```|`[^`\n]*`|\]\((?:https?|lindo|upload):\/\/(?:[^\s()]|\([^\s()]*\))+\)|(?:https?|lindo|upload):\/\/\S+|\\:[a-z0-9_+-]+(?::t\d+)?:|(?<!\d):([a-z0-9_+-]+(?::t\d+)?):(?!\d)/gi;

export function chatEmojiText(raw: string): string {
  if (!raw.includes(":")) return raw;
  return raw.replace(chatEmojiPattern, (full, code?: string) => code ? unicodeForShortcode(code) ?? full : full);
}
