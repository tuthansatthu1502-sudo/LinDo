/**
 * @vitest-environment jsdom
 */
import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  VerticalFloorScrubber,
  floorForVerticalScrubberFraction,
  verticalScrubberFractionForFloor,
} from "../components/ReaderModeFeatures";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

const mountedRoots: Array<{ root: Root; el: HTMLDivElement }> = [];

describe("GitHub #29 optional right-side vertical floor scrubber", () => {
  afterEach(() => {
    while (mountedRoots.length) {
      const item = mountedRoots.pop()!;
      act(() => item.root.unmount());
      item.el.remove();
    }
  });

  it("maps floor numbers and fractions symmetrically and clamps bounds", () => {
    expect(verticalScrubberFractionForFloor(1, 100)).toBe(0);
    expect(verticalScrubberFractionForFloor(100, 100)).toBe(1);
    expect(verticalScrubberFractionForFloor(1, 1)).toBe(0);
    expect(floorForVerticalScrubberFraction(0, 100)).toBe(1);
    expect(floorForVerticalScrubberFraction(0.5, 101)).toBe(51);
    expect(floorForVerticalScrubberFraction(1, 100)).toBe(100);
    expect(floorForVerticalScrubberFraction(-0.5, 50)).toBe(1);
    expect(floorForVerticalScrubberFraction(1.5, 50)).toBe(50);
  });

  it("stays hidden when disabled or topic has only 1 floor", () => {
    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(
        React.createElement(
          React.Fragment,
          null,
          React.createElement(VerticalFloorScrubber, {
            enabled: false,
            currentFloor: 1,
            totalFloors: 50,
            onJump: vi.fn(),
          }),
          React.createElement(VerticalFloorScrubber, {
            enabled: true,
            currentFloor: 1,
            totalFloors: 1,
            onJump: vi.fn(),
          })
        )
      );
    });
    expect(el.querySelector('[data-testid="vertical-floor-scrubber"]')).toBeNull();
  });

  it("shows live floor bubble while dragging and fires onJump once on pointerup", () => {
    const onJump = vi.fn();
    const el = document.createElement("div");
    document.body.appendChild(el);
    const root = createRoot(el);
    mountedRoots.push({ root, el });

    act(() => {
      root.render(
        React.createElement(VerticalFloorScrubber, {
          enabled: true,
          currentFloor: 1,
          totalFloors: 50,
          onJump,
        })
      );
    });

    const scrubber = el.querySelector<HTMLElement>('[data-testid="vertical-floor-scrubber"]');
    expect(scrubber).not.toBeNull();
    vi.spyOn(scrubber!, "getBoundingClientRect").mockReturnValue({
      top: 100,
      bottom: 300,
      left: 320,
      right: 344,
      width: 24,
      height: 200,
      x: 320,
      y: 100,
      toJSON: () => ({}),
    });

    const makePointerEvent = (type: string, clientY: number) => {
      const ev = new Event(type, { bubbles: true, cancelable: true });
      Object.defineProperty(ev, "clientY", { value: clientY });
      Object.defineProperty(ev, "pointerId", { value: 1 });
      return ev;
    };

    act(() => {
      scrubber!.dispatchEvent(makePointerEvent("pointerdown", 100));
    });
    act(() => {
      scrubber!.dispatchEvent(makePointerEvent("pointermove", 200));
    });

    const bubble = el.querySelector<HTMLElement>('[data-testid="vertical-floor-scrubber-bubble"]');
    expect(bubble).not.toBeNull();
    expect(bubble!.textContent).toMatch(/#2[56]\s*\/\s*50/);
    expect(onJump).toHaveBeenCalledTimes(0);

    act(() => {
      scrubber!.dispatchEvent(makePointerEvent("pointerup", 200));
    });
    expect(onJump).toHaveBeenCalledTimes(1);
    const target = onJump.mock.calls[0][0];
    expect(target).toBeGreaterThanOrEqual(25);
    expect(target).toBeLessThanOrEqual(26);
    expect(el.querySelector('[data-testid="vertical-floor-scrubber-bubble"]')).toBeNull();
  });
});
