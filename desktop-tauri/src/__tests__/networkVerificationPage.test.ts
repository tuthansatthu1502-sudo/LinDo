// @vitest-environment node
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const source = readFileSync(new URL("../../src-tauri/src/bridge.rs", import.meta.url), "utf8");
const inspect = source.match(/const DESKTOP_VERIFY_PAGE_PROBE_JS: &str = r#"(.+?)"#;/s)?.[1];
if (!inspect) throw new Error("Desktop verification probe is missing");

function submitDocument(url: string, status: number, challenged = false) {
  const doc = {
    title: challenged ? "Just a moment..." : "Page not found",
    querySelector: () => null,
    getElementById: () => null,
  };
  const performance = { getEntriesByType: () => [{ name: url, responseStatus: status }] };
  return new Function("doc", "location", "performance", `return (${inspect})(doc, null)`)(
    doc, new URL(url), performance
  );
}

describe("verification main document status", () => {
  it("identifies the exact same-origin fallback 404 when native status is unavailable", () => {
    expect(submitDocument("https://linux.do/challenge?fixture=1", 404)).toMatchObject({ origin404: true });
  });

  it("keeps path lookalikes, third-party documents and real challenges separate", () => {
    expect(submitDocument("https://linux.do/challenge-extra", 404).origin404).toBeUndefined();
    expect(submitDocument("https://other.example/challenge", 404).origin404).toBeUndefined();
    expect(submitDocument("https://linux.do/challenge", 404, true)).toMatchObject({ challenge: true });
    expect(submitDocument("https://linux.do/challenge", 200).origin404).toBeUndefined();
  });
});
