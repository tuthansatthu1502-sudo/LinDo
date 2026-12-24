/**
 * @vitest-environment jsdom
 */
import { afterEach, describe, expect, it, vi } from "vitest";
import { copyTextSafely } from "../lib/clipboard";

describe("GitHub #21 residue: copyTextSafely clipboard fallback", () => {
  const originalClipboard = navigator.clipboard;
  const originalExecCommand = document.execCommand;

  afterEach(() => {
    Object.defineProperty(navigator, "clipboard", {
      value: originalClipboard,
      configurable: true,
    });
    Object.defineProperty(document, "execCommand", {
      value: originalExecCommand,
      configurable: true,
    });
    document.body.innerHTML = "";
  });

  it("returns true when navigator.clipboard.writeText succeeds", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", {
      value: { writeText },
      configurable: true,
    });
    await expect(copyTextSafely("abc")).resolves.toBe(true);
    expect(writeText).toHaveBeenCalledWith("abc");
  });

  it("falls back to execCommand on NotAllowedError without unhandled rejection and restores focus", async () => {
    const writeText = vi
      .fn()
      .mockRejectedValue(new DOMException("The request is not allowed", "NotAllowedError"));
    Object.defineProperty(navigator, "clipboard", {
      value: { writeText },
      configurable: true,
    });
    const execCommand = vi.fn(() => true);
    Object.defineProperty(document, "execCommand", {
      value: execCommand,
      configurable: true,
    });

    const btn = document.createElement("button");
    document.body.appendChild(btn);
    btn.focus();

    await expect(copyTextSafely("hello")).resolves.toBe(true);
    expect(execCommand).toHaveBeenCalledWith("copy");
    expect(document.activeElement).toBe(btn);
    expect(document.querySelectorAll("textarea").length).toBe(0);
  });

  it("returns false without throwing when both clipboard API and execCommand fail", async () => {
    const writeText = vi
      .fn()
      .mockRejectedValue(new DOMException("Denied", "NotAllowedError"));
    Object.defineProperty(navigator, "clipboard", {
      value: { writeText },
      configurable: true,
    });
    const execCommand = vi.fn(() => false);
    Object.defineProperty(document, "execCommand", {
      value: execCommand,
      configurable: true,
    });

    await expect(copyTextSafely("hello")).resolves.toBe(false);
    expect(document.querySelectorAll("textarea").length).toBe(0);
  });
});
