import React, { useEffect, useRef, useState } from "react";
import type { FloatingRefreshEdge } from "../lib/types";
import { SmoothRefreshIcon } from "./SecondaryScreens";

export const FLOATING_REFRESH_DEFAULT_EDGE: FloatingRefreshEdge = "right";
export const FLOATING_REFRESH_DEFAULT_Y_RATIO = 0.82;
export const FLOATING_REFRESH_MIN_Y_RATIO = 0.08;
export const FLOATING_REFRESH_MAX_Y_RATIO = 0.92;
export const FLOATING_REFRESH_BUTTON_SIZE = 40;
export const FLOATING_REFRESH_EDGE_INSET = 18;
export const FLOATING_REFRESH_TOP_INSET = 64;
export const FLOATING_REFRESH_BOTTOM_INSET = 68;
export const FLOATING_REFRESH_DRAG_THRESHOLD_PX = 6;

export function normalizeFloatingRefreshEdge(raw: unknown): FloatingRefreshEdge {
  return raw === "left" ? "left" : "right";
}

export function clampFloatingRefreshYRatio(raw: unknown): number {
  const n = typeof raw === "number" ? raw : Number(raw);
  if (!Number.isFinite(n)) return FLOATING_REFRESH_DEFAULT_Y_RATIO;
  return Math.min(FLOATING_REFRESH_MAX_Y_RATIO, Math.max(FLOATING_REFRESH_MIN_Y_RATIO, n));
}

export function resolveFloatingRefreshPosition(params: {
  containerWidth: number;
  containerHeight: number;
  edge: FloatingRefreshEdge;
  yRatio: number;
  buttonSize?: number;
  edgeInset?: number;
  topInset?: number;
  bottomInset?: number;
}): { left: number; top: number } {
  const buttonSize = params.buttonSize ?? FLOATING_REFRESH_BUTTON_SIZE;
  const edgeInset = params.edgeInset ?? FLOATING_REFRESH_EDGE_INSET;
  const topInset = params.topInset ?? FLOATING_REFRESH_TOP_INSET;
  const bottomInset = params.bottomInset ?? FLOATING_REFRESH_BOTTOM_INSET;

  const maxLeft = Math.max(edgeInset, params.containerWidth - edgeInset - buttonSize);
  const left = params.edge === "left" ? edgeInset : maxLeft;

  const minTop = topInset;
  const maxTop = Math.max(minTop, params.containerHeight - bottomInset - buttonSize);
  const ratio = clampFloatingRefreshYRatio(params.yRatio);
  const top = minTop + ratio * (maxTop - minTop);

  return {
    left: Math.round(left),
    top: Math.round(top),
  };
}

export function snapFloatingRefreshDrag(params: {
  left: number;
  top: number;
  containerWidth: number;
  containerHeight: number;
  buttonSize?: number;
  topInset?: number;
  bottomInset?: number;
}): { edge: FloatingRefreshEdge; yRatio: number } {
  const buttonSize = params.buttonSize ?? FLOATING_REFRESH_BUTTON_SIZE;
  const topInset = params.topInset ?? FLOATING_REFRESH_TOP_INSET;
  const bottomInset = params.bottomInset ?? FLOATING_REFRESH_BOTTOM_INSET;

  const centerX = params.left + buttonSize / 2;
  const edge: FloatingRefreshEdge = centerX < params.containerWidth / 2 ? "left" : "right";

  const minTop = topInset;
  const maxTop = Math.max(minTop, params.containerHeight - bottomInset - buttonSize);
  const span = maxTop - minTop;
  const rawRatio = span > 0 ? (params.top - minTop) / span : FLOATING_REFRESH_DEFAULT_Y_RATIO;
  return {
    edge,
    yRatio: clampFloatingRefreshYRatio(rawRatio),
  };
}

export const FloatingRefreshButton: React.FC<{
  containerRef: React.RefObject<HTMLElement | null>;
  edge: FloatingRefreshEdge;
  yRatio: number;
  refreshing: boolean;
  failed?: boolean;
  resetKey?: string | number;
  targetLabel?: string;
  onRefresh: () => void;
  onPositionChange: (edge: FloatingRefreshEdge, yRatio: number) => void;
}> = ({
  containerRef,
  edge,
  yRatio,
  refreshing,
  failed = false,
  resetKey,
  targetLabel = "刷新当前页面",
  onRefresh,
  onPositionChange,
}) => {
  const normalizedEdge = normalizeFloatingRefreshEdge(edge);
  const normalizedYRatio = clampFloatingRefreshYRatio(yRatio);

  const [containerSize, setContainerSize] = useState<{ width: number; height: number }>(() => ({
    width: typeof window !== "undefined" ? Math.max(320, window.innerWidth - 76) : 960,
    height: typeof window !== "undefined" ? Math.max(360, window.innerHeight) : 720,
  }));
  const [dragCoords, setDragCoords] = useState<{ left: number; top: number } | null>(null);
  const [isDragging, setIsDragging] = useState(false);

  const suppressNextClickRef = useRef(false);
  const dragSessionRef = useRef<{
    pointerId: number;
    startClientX: number;
    startClientY: number;
    startLeft: number;
    startTop: number;
    containerWidth: number;
    containerHeight: number;
    moved: boolean;
    lastLeft: number;
    lastTop: number;
  } | null>(null);
  const onPositionChangeRef = useRef(onPositionChange);
  onPositionChangeRef.current = onPositionChange;

  useEffect(() => {
    const measure = () => {
      const rect = containerRef.current?.getBoundingClientRect();
      if (rect && rect.width > 0 && rect.height > 0) {
        setContainerSize({ width: rect.width, height: rect.height });
      } else if (typeof window !== "undefined") {
        setContainerSize({
          width: Math.max(320, window.innerWidth - 76),
          height: Math.max(360, window.innerHeight),
        });
      }
    };
    measure();
    const el = containerRef.current;
    let ro: ResizeObserver | null = null;
    if (el && typeof ResizeObserver !== "undefined") {
      ro = new ResizeObserver(measure);
      ro.observe(el);
    }
    window.addEventListener("resize", measure);
    return () => {
      ro?.disconnect();
      window.removeEventListener("resize", measure);
    };
  }, [containerRef]);

  useEffect(() => {
    const handlePointerMove = (e: PointerEvent) => {
      const sess = dragSessionRef.current;
      if (!sess || e.pointerId !== sess.pointerId) return;
      const dx = e.clientX - sess.startClientX;
      const dy = e.clientY - sess.startClientY;
      if (!sess.moved && Math.hypot(dx, dy) < FLOATING_REFRESH_DRAG_THRESHOLD_PX) {
        return;
      }
      if (!sess.moved) {
        sess.moved = true;
        setIsDragging(true);
      }
      const maxLeft = Math.max(
        FLOATING_REFRESH_EDGE_INSET,
        sess.containerWidth - FLOATING_REFRESH_EDGE_INSET - FLOATING_REFRESH_BUTTON_SIZE
      );
      const minTop = FLOATING_REFRESH_TOP_INSET;
      const maxTop = Math.max(
        minTop,
        sess.containerHeight - FLOATING_REFRESH_BOTTOM_INSET - FLOATING_REFRESH_BUTTON_SIZE
      );
      const nextLeft = Math.min(maxLeft, Math.max(FLOATING_REFRESH_EDGE_INSET, sess.startLeft + dx));
      const nextTop = Math.min(maxTop, Math.max(minTop, sess.startTop + dy));
      sess.lastLeft = nextLeft;
      sess.lastTop = nextTop;
      setDragCoords({ left: Math.round(nextLeft), top: Math.round(nextTop) });
    };

    const finishDrag = (e: PointerEvent) => {
      const sess = dragSessionRef.current;
      if (!sess || e.pointerId !== sess.pointerId) return;
      dragSessionRef.current = null;
      if (sess.moved) {
        suppressNextClickRef.current = true;
        setIsDragging(false);
        setDragCoords(null);
        const snapped = snapFloatingRefreshDrag({
          left: sess.lastLeft,
          top: sess.lastTop,
          containerWidth: sess.containerWidth,
          containerHeight: sess.containerHeight,
        });
        onPositionChangeRef.current(snapped.edge, snapped.yRatio);
      }
    };

    window.addEventListener("pointermove", handlePointerMove);
    window.addEventListener("pointerup", finishDrag);
    window.addEventListener("pointercancel", finishDrag);
    return () => {
      window.removeEventListener("pointermove", handlePointerMove);
      window.removeEventListener("pointerup", finishDrag);
      window.removeEventListener("pointercancel", finishDrag);
    };
  }, []);

  const restingPos = resolveFloatingRefreshPosition({
    containerWidth: containerSize.width,
    containerHeight: containerSize.height,
    edge: normalizedEdge,
    yRatio: normalizedYRatio,
  });
  const activePos = dragCoords ?? restingPos;

  return (
    <button
      type="button"
      data-floating-refresh="true"
      data-edge={normalizedEdge}
      data-dragging={isDragging ? "true" : "false"}
      aria-label={targetLabel}
      title={`${targetLabel}（可拖动贴边）`}
      className="lindo-floating-refresh-btn lindo-no-drag"
      style={{
        left: `${activePos.left}px`,
        top: `${activePos.top}px`,
        width: `${FLOATING_REFRESH_BUTTON_SIZE}px`,
        height: `${FLOATING_REFRESH_BUTTON_SIZE}px`,
        transition: isDragging
          ? "none"
          : "left 220ms cubic-bezier(0.22, 1, 0.36, 1), top 220ms cubic-bezier(0.22, 1, 0.36, 1), background-color 140ms ease, transform 140ms ease",
      }}
      onPointerDown={(e) => {
        if (e.button !== 0 && e.pointerType === "mouse") return;
        const rect = containerRef.current?.getBoundingClientRect();
        const cw = rect && rect.width > 0 ? rect.width : containerSize.width;
        const ch = rect && rect.height > 0 ? rect.height : containerSize.height;
        const startPos = resolveFloatingRefreshPosition({
          containerWidth: cw,
          containerHeight: ch,
          edge: normalizedEdge,
          yRatio: normalizedYRatio,
        });
        suppressNextClickRef.current = false;
        dragSessionRef.current = {
          pointerId: e.pointerId,
          startClientX: e.clientX,
          startClientY: e.clientY,
          startLeft: startPos.left,
          startTop: startPos.top,
          containerWidth: cw,
          containerHeight: ch,
          moved: false,
          lastLeft: startPos.left,
          lastTop: startPos.top,
        };
      }}
      onClick={() => {
        if (suppressNextClickRef.current) {
          suppressNextClickRef.current = false;
          return;
        }
        onRefresh();
      }}
    >
      <SmoothRefreshIcon
        spinning={refreshing}
        failed={failed}
        resetKey={resetKey}
        size={17}
      />
    </button>
  );
};
