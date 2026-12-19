import { findCategoryMeta, siteRequest, type CommunitySearchHit } from "./api";
import type { PastedLinuxDoLinkTarget } from "./cooked";

const LAST_FLOOR_SENTINEL = 999_999;
const MAX_CACHE_ENTRIES = 48;

const previewCache = new Map<string, CommunitySearchHit>();

export function searchDirectLinkPreviewKey(
  target: PastedLinuxDoLinkTarget,
  ownerScope = "default"
): string {
  const scope = ownerScope.trim() || "default";
  return target.kind === "topic"
    ? `${scope}|t:${target.topicId}:${target.postNumber ?? 1}`
    : `${scope}|p:${target.postId}`;
}

export function getCachedSearchDirectLinkPreview(
  target: PastedLinuxDoLinkTarget,
  ownerScope = "default"
): CommunitySearchHit | null {
  return previewCache.get(searchDirectLinkPreviewKey(target, ownerScope)) ?? null;
}

/** 预览未就绪 / 加载失败时，与普通搜索结果同版式的占位标题。 */
export function formatSearchDirectLinkFallbackTitle(target: PastedLinuxDoLinkTarget): string {
  if (target.kind === "post") return `楼层链接 #${target.postId}`;
  const floorSuffix =
    target.postNumber === LAST_FLOOR_SENTINEL
      ? " · 末楼"
      : target.postNumber && target.postNumber > 1
        ? ` · 第 ${target.postNumber} 楼`
        : "";
  return `帖子 #${target.topicId}${floorSuffix}`;
}

function toPlainText(html: string): string {
  return html
    .replace(/<[^>]*>/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&hellip;/g, "…")
    .replace(/&nbsp;/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function rememberPreview(key: string, hit: CommunitySearchHit) {
  previewCache.delete(key);
  previewCache.set(key, hit);
  while (previewCache.size > MAX_CACHE_ENTRIES) {
    const eldest = previewCache.keys().next().value;
    if (eldest === undefined) break;
    previewCache.delete(eldest);
  }
}

function likeCountOf(post: any): number {
  const direct = Number(post?.like_count);
  if (Number.isFinite(direct) && direct > 0) return direct;
  const summary = Array.isArray(post?.actions_summary)
    ? post.actions_summary.find((a: any) => Number(a?.id) === 2)
    : undefined;
  const fromSummary = Number(summary?.count);
  return Number.isFinite(fromSummary) && fromSummary > 0 ? fromSummary : 0;
}

/**
 * 粘贴帖子链接的后台静默预览：仅以 `Discourse-Background: true` 读取 `/t/{id}.json`（不计浏览），
 * 遇到验证 / 限流 / 失败一律静默返回 null，绝不弹验证；同一链接只请求一次。
 */
export async function fetchSearchDirectLinkPreview(
  target: PastedLinuxDoLinkTarget,
  ownerScope = "default"
): Promise<CommunitySearchHit | null> {
  if (target.kind !== "topic" || !(target.topicId > 0)) return null;
  const key = searchDirectLinkPreviewKey(target, ownerScope);
  const cached = previewCache.get(key);
  if (cached) return cached;
  const floor =
    target.postNumber && target.postNumber > 1 && target.postNumber !== LAST_FLOOR_SENTINEL
      ? target.postNumber
      : undefined;
  const url = floor
    ? `https://linux.do/t/${target.topicId}/${floor}.json`
    : `https://linux.do/t/${target.topicId}.json`;
  try {
    const res = await siteRequest(url, "GET", undefined, { "Discourse-Background": "true" }, { silentDiag: true });
    if (res.isChallenge || res.isUnauthenticated || res.status < 200 || res.status >= 300) return null;
    let data: any;
    try {
      data = JSON.parse(res.body);
    } catch {
      return null;
    }
    const title = toPlainText(String(data?.title || data?.fancy_title || ""));
    if (!title) return null;
    const posts: any[] = Array.isArray(data?.post_stream?.posts) ? data.post_stream.posts : [];
    const post =
      (floor ? posts.find((p) => Number(p?.post_number) === floor) : undefined) ??
      posts.find((p) => Number(p?.post_number) === 1) ??
      posts[0];
    const createdBy = data?.details?.created_by;
    const catId = data?.category_id ? Number(data.category_id) : undefined;
    const catMeta = findCategoryMeta(catId);
    const hit: CommunitySearchHit = {
      id: `direct_${target.topicId}_${post?.post_number ?? 1}`,
      topicId: target.topicId,
      postNumber: Number(post?.post_number || 1),
      visited: Number(data?.last_read_post_number ?? 0) > 0,
      title,
      blurb: toPlainText(String(post?.cooked || "")).slice(0, 220),
      username: String(post?.username || createdBy?.username || ""),
      avatarTemplate: String(post?.avatar_template || createdBy?.avatar_template || ""),
      createdAt: String(post?.created_at || data?.created_at || ""),
      categoryId: catId,
      categoryName: catMeta?.displayName,
      categoryColorHex: catMeta?.colorHex,
      likeCount: likeCountOf(post),
      postsCount: Number(data?.posts_count || 1),
    };
    rememberPreview(key, hit);
    return hit;
  } catch {
    return null;
  }
}

export function clearSearchDirectLinkPreviewCacheForTest() {
  previewCache.clear();
}
