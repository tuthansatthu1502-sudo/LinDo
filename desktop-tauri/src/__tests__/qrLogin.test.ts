import React, { act } from "react";
import { createRoot } from "react-dom/client";
import { clearMocks, mockIPC, mockWindows } from "@tauri-apps/api/mocks";
import { describe, expect, it, vi } from "vitest";
import { App } from "../App";
import {
  decodeQrFromRgba,
  decodeQrMatrix,
  encodeQrLoginPayload,
  encodeQrMatrix,
  encodeQrSvg,
  isQrLoginUri,
  parseQrLoginPayload,
} from "../lib/qrLogin";
import { flushDiagPersistenceNow, redactDiagText } from "../lib/diagnostics";

describe("Cross-device QR login", () => {
  it("parses and encodes lindo:// v2 payloads with exact mobile parity", () => {
    const now = 1_795_436_436_560;
    const uri = encodeQrLoginPayload("key_64_hex", "otp_64_hex", "中文昵称_lucas", 0);
    expect(isQrLoginUri(uri)).toBe(true);

    const parsed = parseQrLoginPayload(uri, now);
    expect(parsed.valid).toBe(true);
    if (parsed.valid) {
      expect(parsed.payload).toEqual({
        version: 2,
        apiKey: "key_64_hex",
        otp: "otp_64_hex",
        username: "中文昵称_lucas",
        expiresAtEpochMs: 0,
      });
    }

    const tripleSlash = parseQrLoginPayload(
      "lindo:///qr-login?v=2&k=alt_k&o=alt_o&u=alice&exp=1895436436560",
      now
    );
    expect(tripleSlash.valid).toBe(true);

    const expired = parseQrLoginPayload(
      "lindo://qr-login?v=2&k=k1&o=o1&u=bob&exp=1700000000000",
      now
    );
    expect(expired).toEqual({ valid: false, message: "登录二维码已过期，请重新生成" });

    const unsupported = parseQrLoginPayload("lindo://qr-login?v=9&k=k1&o=o1", now);
    expect(unsupported).toEqual({
      valid: false,
      message: "二维码版本不受支持，请升级客户端",
    });

    const otherUrl = parseQrLoginPayload("https://lindo.app/#download", now);
    expect(otherUrl).toEqual({ valid: false, message: "不是 Lindo 登录二维码" });
  });

  it("round-trips long multi-block QR payloads across L/M/Q/H with Reed-Solomon error recovery", () => {
    const longUri = encodeQrLoginPayload(
      "a1b2c3d4".repeat(8),
      "f0e1d2c3".repeat(8),
      "测试长用户名_跨端扫码_2026",
      1_895_436_436_560
    );
    expect(longUri.length).toBeGreaterThan(150);

    const svg = encodeQrSvg(longUri, 2, "M");
    expect(svg.size).toBeGreaterThan(45);
    expect(svg.path.startsWith("M")).toBe(true);

    for (const ecc of ["L", "M", "Q", "H"] as const) {
      const mat = encodeQrMatrix(longUri, ecc);
      expect(decodeQrMatrix(mat)).toBe(longUri);

      const damaged = mat.map((row) => Uint8Array.from(row));
      for (let t = 0; t < 5; t++) {
        const rr = 10 + ((t * 7) % (damaged.length - 20));
        const cc = 10 + ((t * 11) % (damaged.length - 20));
        damaged[rr][cc] ^= 1;
      }
      expect(decodeQrMatrix(damaged)).toBe(longUri);
    }
  });

  it("decodes QR code from simulated full-screen mobile screenshot RGBA buffer", () => {
    const uri = encodeQrLoginPayload("k_32_abcdef012345", "o_32_987654fedcba", "lucas", 0);
    const mat = encodeQrMatrix(uri, "M");
    const dim = mat.length;
    const W = 720;
    const H = 1560;
    const rgba = new Uint8ClampedArray(W * H * 4);
    for (let i = 0; i < W * H; i++) {
      rgba[i * 4] = 20;
      rgba[i * 4 + 1] = 22;
      rgba[i * 4 + 2] = 28;
      rgba[i * 4 + 3] = 255;
    }

    const card = 420;
    const cx0 = Math.floor((W - card) / 2);
    const cy0 = 420;
    for (let y = cy0; y < cy0 + card; y++) {
      for (let x = cx0; x < cx0 + card; x++) {
        const idx = (y * W + x) * 4;
        rgba[idx] = 255;
        rgba[idx + 1] = 255;
        rgba[idx + 2] = 255;
      }
    }

    const scale = 6;
    const qx0 = Math.floor((W - dim * scale) / 2);
    const qy0 = cy0 + Math.floor((card - dim * scale) / 2);
    for (let r = 0; r < dim; r++) {
      for (let c = 0; c < dim; c++) {
        if (mat[r][c] === 1) {
          for (let dy = 0; dy < scale; dy++) {
            for (let dx = 0; dx < scale; dx++) {
              const idx = ((qy0 + r * scale + dy) * W + (qx0 + c * scale + dx)) * 4;
              rgba[idx] = 17;
              rgba[idx + 1] = 24;
              rgba[idx + 2] = 39;
            }
          }
        }
      }
    }

    expect(decodeQrFromRgba(rgba, W, H)).toBe(uri);
  });

  it("opens a provider QR from the signed-in profile below account management", async () => {
    vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
    const grant = vi.fn(() => ({
      uri: encodeQrLoginPayload("test_key", "test_otp", "alice", 0),
      username: "alice", expiresAtEpochMs: 0,
    }));
    mockWindows("main");
    mockIPC(command => {
      if (command === "bootstrap_state") return {
        platform: "macos", isAuthorized: true,
        state: { currentUser: { username: "alice", userId: 1, trustLevel: 3 } },
      };
      if (command === "site_request") return { status: 200, body: "{}" };
      if (command === "generate_qr_login") return grant();
      return {};
    }, { shouldMockEvents: true });
    const container = document.body.appendChild(document.createElement("div"));
    const root = createRoot(container);
    const button = (label: string) => Array.from(container.querySelectorAll("button"))
      .find(node => node.textContent?.trim().startsWith(label));
    try {
      await act(async () => root.render(React.createElement(App)));
      await act(async () => button("我的")!.click());
      const qr = button("登录二维码")!;
      expect(button("账号管理")!.compareDocumentPosition(qr) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
      expect(qr.compareDocumentPosition(button("外观")!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
      expect(grant).not.toHaveBeenCalled();
      await act(async () => qr.click());
      expect(grant).toHaveBeenCalledTimes(1);
      expect(document.querySelector('svg[aria-label="Lindo 跨设备登录二维码"]')).toBeTruthy();
      expect(document.body.textContent).toContain("复制登录口令");
      expect(document.body.textContent).not.toContain("粘贴口令");
    } finally {
      await act(async () => root.unmount());
      container.remove();
      flushDiagPersistenceNow();
      localStorage.clear();
      clearMocks();
      vi.unstubAllGlobals();
    }
  });

  it("masks grants in older cached entries before display, export and the next save", async () => {
    // Simulate a cold start with the old disk cache, independent of the current app session.
    vi.resetModules();
    const { buildDiagReport, flushDiagPersistenceNow, getDiagEntries } = await import("../lib/diagnostics");
    const key = "lindo_desktop_diag_v1";
    const grant = "lindo://qr-login/?v=2&k=fakekey&o=fakeotp&u=fakeuser";
    localStorage.setItem(key, JSON.stringify([{
      id: 1, timestampIso: new Date().toISOString(), category: "AUTH", level: "WARN", tag: "qr",
      summary: grant, detail: grant.replace("fakekey", "<REDACTED>"), path: grant, note: grant,
    }]));
    try {
      const safe = "lindo://qr-login?<REDACTED>";
      expect(getDiagEntries()[0]).toMatchObject({ summary: safe, detail: safe, path: safe, note: safe });
      expect(buildDiagReport("test", false)).not.toMatch(/fakekey|fakeotp|fakeuser/);
      flushDiagPersistenceNow();
      expect(localStorage.getItem(key)).not.toMatch(/fakekey|fakeotp|fakeuser/);
    } finally {
      localStorage.removeItem(key);
    }
  });

  it("redacts QR login apiKey (k) and otp (o) secrets in desktop diagnostics like Android", () => {
    const rawQr =
      "lindo://qr-login?v=2&k=secret_api_key_value&o=secret_otp_value&u=lucas&exp=0";
    for (const scheme of ["lindo:", "lindo:/"]) {
      expect(redactDiagText(rawQr.replace("lindo://", scheme))).toBe("lindo://qr-login?<REDACTED>");
    }
    const redacted = redactDiagText(`failed redeeming ${rawQr}`);
    expect(redacted).toBe("failed redeeming lindo://qr-login?<REDACTED>");
    for (const prefix of ["lindo:///qr-login", "lindo://qr-login/", "lindo:///qr-login/", "LINDO:////qr-login/sub"]) {
      const uri = rawQr.replace("lindo://qr-login", prefix);
      expect(parseQrLoginPayload(uri).valid).toBe(true);
      const safe = redactDiagText("收到 " + uri + " lindo://go/apps?test=1");
      expect(safe).toBe("收到 lindo://qr-login?<REDACTED> lindo://go/apps?test=1");
      expect(redactDiagText(safe)).toBe(safe);
    }
  });
});
