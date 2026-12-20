import type { PostItemModel, TopicDetailModel } from "./types";

export interface InlineReplyJumpTarget {
  topicId: number;
  parentPostId: number;
  parentFloor: number;
  replyPost: PostItemModel;
  nonce: number;
}

export type PostReplyNavigationPlan =
  | {
      mode: "inline";
      parentPostId: number;
      parentFloor: number;
      nextDetail: TopicDetailModel;
    }
  | {
      mode: "tail_immediate";
      targetFloor: number;
      nextDetail: TopicDetailModel;
    }
  | {
      mode: "tail_fetch";
      targetFloor: number;
      tailFetchIds: number[];
      fallbackDetail: TopicDetailModel;
    };

/**
 * Returns stream IDs that appear AFTER the last currently loaded post in `detail.posts`
 * and are not yet present in `detail.posts`. Empty means the reader is already at the true tail.
 */
export function getUnloadedAfterTailIds(detail: TopicDetailModel): number[] {
  if (!detail.posts.length || !detail.streamIds.length) return [];
  const loadedIds = new Set(detail.posts.map((p) => p.id));
  const lastPost = detail.posts[detail.posts.length - 1];
  const lastIdx = detail.streamIds.indexOf(lastPost.id);
  if (lastIdx >= 0) {
    return detail.streamIds.slice(lastIdx + 1).filter((id) => !loadedIds.has(id));
  }
  if (detail.highestPostNumber && lastPost.postNumber < detail.highestPostNumber) {
    return detail.streamIds.filter((id) => !loadedIds.has(id));
  }
  return [];
}

/**
 * Plans how a newly published reply should update `TopicDetailModel` and where the reader should land:
 * - Case 1: Replying to a specific floor `#K` (`K >= 2`) that is currently loaded in `prev.posts`:
 *   land directly on the inline child reply under `#K`, bump `#K.replyCount`, and NEVER create an
 *   artificial `#20 -> #81` middle gap when `prev` is not at the true tail.
 * - Case 2: Replying to the topic / OP `#1` (or an unloaded `#K`):
 *   - If already at true tail (`unloadedAfterTail.length === 0`), append `newPost` and jump to `#N`.
 *   - If not at true tail (`unloadedAfterTail.length > 0`), fetch the true tail window (last 20 stream IDs
 *     ending with `newPost.id`, with `fallbackDetail` guaranteed if network fails) before jumping to `#N`.
 */
export function planPostReplyUpdate(
  prev: TopicDetailModel,
  newPost: PostItemModel,
  mergePost: (existing: PostItemModel | undefined, incoming: PostItemModel) => PostItemModel
): PostReplyNavigationPlan {
  const unloadedAfterTail = getUnloadedAfterTailIds(prev);
  const existingPostMap = new Map(prev.posts.map((p) => [p.id, p]));
  const isNewReply = !prev.streamIds.includes(newPost.id) && !existingPostMap.has(newPost.id);
  const nextStreamIds = isNewReply ? [...prev.streamIds, newPost.id] : prev.streamIds;
  const nextPostsCount = prev.postsCount + Number(isNewReply);
  const nextHighestPostNumber = Math.max(prev.highestPostNumber ?? 0, newPost.postNumber);

  const parentFloor =
    newPost.replyToPostNumber && newPost.replyToPostNumber >= 2
      ? newPost.replyToPostNumber
      : null;
  const parentPost = parentFloor
    ? prev.posts.find((p) => p.postNumber === parentFloor)
    : undefined;

  if (parentPost && parentFloor !== null) {
    const existingChildCount = prev.posts.filter(
      (p) =>
        p.replyToPostNumber === parentFloor &&
        !p.isDeletedTombstone &&
        !p.isSmallAction &&
        p.id !== newPost.id
    ).length;
    const bumpedParent: PostItemModel = {
      ...parentPost,
      replyCount: Math.max(parentPost.replyCount + Number(isNewReply), existingChildCount + 1),
    };
    existingPostMap.set(parentPost.id, bumpedParent);
    // Only append `#N` to the main `posts` list if we are already at the true tail;
    // on paginated long topics (`#1..#20` of 80), keep `#1..#20` contiguous so no 60-post gap forms!
    if (unloadedAfterTail.length === 0) {
      existingPostMap.set(newPost.id, mergePost(existingPostMap.get(newPost.id), newPost));
    }
    return {
      mode: "inline",
      parentPostId: parentPost.id,
      parentFloor: parentPost.postNumber,
      nextDetail: {
        ...prev,
        postsCount: nextPostsCount,
        highestPostNumber: nextHighestPostNumber,
        streamIds: nextStreamIds,
        posts: Array.from(existingPostMap.values()).sort((a, b) => a.postNumber - b.postNumber),
      },
    };
  }

  existingPostMap.set(newPost.id, mergePost(existingPostMap.get(newPost.id), newPost));
  const detailWithNewPost: TopicDetailModel = {
    ...prev,
    postsCount: nextPostsCount,
    highestPostNumber: nextHighestPostNumber,
    streamIds: nextStreamIds,
    posts: Array.from(existingPostMap.values()).sort((a, b) => a.postNumber - b.postNumber),
  };

  if (unloadedAfterTail.length === 0) {
    return {
      mode: "tail_immediate",
      targetFloor: newPost.postNumber,
      nextDetail: detailWithNewPost,
    };
  }

  const tailFetchIds = nextStreamIds.slice(-20);
  return {
    mode: "tail_fetch",
    targetFloor: newPost.postNumber,
    tailFetchIds,
    fallbackDetail: detailWithNewPost,
  };
}

/**
 * Merges a freshly fetched tail batch + guaranteed `newPost` into `prev` after a paginated topic reply.
 */
export function mergePublishedTailPosts(
  prev: TopicDetailModel,
  fetchedTailPosts: readonly PostItemModel[],
  newPost: PostItemModel,
  mergePost: (existing: PostItemModel | undefined, incoming: PostItemModel) => PostItemModel
): TopicDetailModel {
  const existingPostMap = new Map(prev.posts.map((p) => [p.id, p]));
  const streamSet = new Set(prev.streamIds);
  const nextStreamIds = [...prev.streamIds];
  let addedNewCount = 0;

  for (const item of [...fetchedTailPosts, newPost]) {
    const isBrandNewToStream = !streamSet.has(item.id) && !existingPostMap.has(item.id);
    if (!streamSet.has(item.id)) {
      streamSet.add(item.id);
      nextStreamIds.push(item.id);
    }
    if (isBrandNewToStream) {
      addedNewCount += 1;
    }
    existingPostMap.set(item.id, mergePost(existingPostMap.get(item.id), item));
  }

  const posts = Array.from(existingPostMap.values()).sort((a, b) => a.postNumber - b.postNumber);
  const highestPostNumber = posts.reduce(
    (max, p) => Math.max(max, p.postNumber),
    Math.max(prev.highestPostNumber ?? 0, newPost.postNumber)
  );
  return {
    ...prev,
    postsCount: Math.max(prev.postsCount + addedNewCount, nextStreamIds.length),
    highestPostNumber,
    streamIds: nextStreamIds,
    posts,
  };
}

/**
 * Computes the fallback tail floor number when `publishReply` returns `post == null`
 * so the reader jumps to the tail rather than resetting to `scrollTop = 0` (`#1`).
 */
export function resolveFallbackReplyTailFloor(
  detail: Pick<TopicDetailModel, "highestPostNumber" | "postsCount"> | null | undefined,
  summary: { highestPostNumber?: number; postsCount?: number } | null | undefined
): number {
  const knownHighest = Math.max(
    detail?.highestPostNumber ?? 0,
    detail?.postsCount ?? 0,
    summary?.highestPostNumber ?? 0,
    summary?.postsCount ?? 0,
    1
  );
  return knownHighest + 1;
}

/**
 * Builds a contiguous post window around `anchorPosts` along `streamIds`, stitching any
 * adjacent cached/existing posts while dropping disjoint far-away windows so scrolling backward
 * from a jumped-to tail (`#481..#500`) hits a hard top edge instead of slipping across a tiny
 * gap placeholder into `#1..#20`.
 */
export function resolveContiguousJumpWindowPosts(params: {
  existingPosts: PostItemModel[];
  anchorPosts: PostItemModel[];
  streamIds: number[];
  cachedPostsById?: ReadonlyMap<number, PostItemModel>;
  unavailableIds?: ReadonlySet<number>;
  isFiltered?: boolean;
}): { posts: PostItemModel[]; replace: boolean } {
  const { existingPosts, anchorPosts, streamIds, cachedPostsById, unavailableIds, isFiltered } = params;
  if (anchorPosts.length === 0) return { posts: existingPosts, replace: false };
  const mergeAll = () => {
    const map = new Map<number, PostItemModel>();
    for (const p of existingPosts) map.set(p.id, p);
    for (const p of anchorPosts) map.set(p.id, p);
    return {
      posts: Array.from(map.values()).sort((a, b) => a.postNumber - b.postNumber),
      replace: false,
    };
  };
  if (isFiltered || streamIds.length === 0) return mergeAll();

  const pool = new Map<number, PostItemModel>();
  if (cachedPostsById) {
    cachedPostsById.forEach((p, id) => pool.set(id, p));
  }
  for (const p of existingPosts) pool.set(p.id, p);
  for (const p of anchorPosts) pool.set(p.id, p);

  const indexById = new Map<number, number>();
  for (let i = 0; i < streamIds.length; i++) indexById.set(streamIds[i], i);

  let minIdx = Number.POSITIVE_INFINITY;
  let maxIdx = Number.NEGATIVE_INFINITY;
  for (const p of anchorPosts) {
    const idx = indexById.get(p.id);
    if (idx === undefined) continue;
    if (idx < minIdx) minIdx = idx;
    if (idx > maxIdx) maxIdx = idx;
  }
  if (!Number.isFinite(minIdx)) return mergeAll();

  const canStep = (id: number) => pool.has(id) || Boolean(unavailableIds?.has(id));
  let start = minIdx;
  while (start > 0 && canStep(streamIds[start - 1])) start -= 1;
  let end = maxIdx;
  while (end < streamIds.length - 1 && canStep(streamIds[end + 1])) end += 1;

  const selected = new Map<number, PostItemModel>();
  for (let i = start; i <= end; i++) {
    const p = pool.get(streamIds[i]);
    if (p) selected.set(p.id, p);
  }
  for (const p of anchorPosts) {
    if (!indexById.has(p.id)) selected.set(p.id, p);
  }
  const windowPosts = Array.from(selected.values()).sort((a, b) => a.postNumber - b.postNumber);
  const droppedExisting = existingPosts.some((p) => !selected.has(p.id));
  return { posts: windowPosts, replace: droppedExisting };
}

/**
 * Decides whether a middle-gap loader sits ABOVE the user's active reading/jump floor
 * so we slice from the bottom of the gap (`slice(-20)`) AND anchor scrollTop to the
 * first floor below the gap (preventing newly inserted posts from pushing the view down!).
 */
export function shouldAnchorMiddleGapFromBelow(params: {
  markerTop: number;
  rootTop: number;
  headerHeight: number;
  lowerFloorNumber: number;
  activeAnchorFloor: number | null;
  scrollingUp?: boolean;
}): boolean {
  if (params.scrollingUp) {
    return true;
  }
  if (params.activeAnchorFloor !== null && params.activeAnchorFloor >= params.lowerFloorNumber) {
    return true;
  }
  if (params.markerTop <= params.rootTop + params.headerHeight + 24) {
    return true;
  }
  return false;
}
