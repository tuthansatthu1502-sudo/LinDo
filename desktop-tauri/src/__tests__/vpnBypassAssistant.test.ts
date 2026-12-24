import React, { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const invokeMock = vi.fn();

vi.mock("@tauri-apps/api/core", () => ({
  invoke: (...args: unknown[]) => invokeMock(...args),
}));

import { VpnBypassAssistantPanel } from "../components/VpnBypassAssistantPanel";
import type { EchDesktopSnapshot, VpnBypassScanReport } from "../lib/types";

function makeReport(): VpnBypassScanReport {
  return {
    platform: "macos",
    processName: "lindo-desktop",
    bundleId: "do.linux.lindo",
    tunActive: true,
    sysProxyActive: false,
    genericClashSnippet:
      "prepend-rules:\n  - PROCESS-NAME,lindo-desktop.exe,DIRECT\n  - PROCESS-NAME,lindo-desktop,DIRECT\n  - PROCESS-NAME,do.linux.lindo,DIRECT",
    genericSingboxSnippet: '{\n  "process_name": ["lindo-desktop.exe", "lindo-desktop"],\n  "outbound": "direct"\n}',
    genericV2raynSnippet: '[{"outboundTag":"direct","process":["lindo-desktop.exe","lindo-desktop"]}]',
    clients: [
      {
        id: "flclash",
        name: "FlClash",
        detected: true,
        running: true,
        supportMode: "clipboard_guide",
        bypassApplied: false,
        hasBackup: false,
        configPath: "~/Library/Application Support/com.follow.clash/database.sqlite",
        restartRequired: false,
        ruleFormat: "clash_yaml",
        ruleSnippet: "prepend-rules:\n  - PROCESS-NAME,lindo-desktop,DIRECT",
        guideSteps: [
          "工具 → 覆写 / 全局规则，置顶添加下方 DIRECT 规则",
          "重连 TUN / 代理后，回此页点「重新检测」",
        ],
        statusNote: "复制规则粘贴至全局规则顶部",
      },
      {
        id: "v2rayn",
        name: "v2rayN",
        detected: true,
        running: false,
        supportMode: "clipboard_guide",
        bypassApplied: false,
        hasBackup: false,
        configPath: "~/Library/Application Support/v2rayN",
        restartRequired: false,
        ruleFormat: "v2rayn_json",
        ruleSnippet: '[{"outboundTag":"direct"}]',
        guideSteps: [
          "设置 → 路由设置 → 添加 direct 规则并上移置顶",
          "重启核心后，回此页点「重新检测」",
        ],
        statusNote: "复制规则粘贴至路由设置并置顶",
      },
    ],
  };
}

let host: HTMLDivElement;
let root: Root;

async function flush() {
  await act(async () => {
    await Promise.resolve();
    await Promise.resolve();
  });
}

describe("VpnBypassAssistantPanel", () => {
  beforeEach(() => {
    invokeMock.mockReset();
    (globalThis as unknown as { IS_REACT_ACT_ENVIRONMENT: boolean }).IS_REACT_ACT_ENVIRONMENT = true;
    Object.defineProperty(navigator, "clipboard", {
      value: { writeText: vi.fn().mockResolvedValue(undefined) },
      configurable: true,
    });
    host = document.createElement("div");
    document.body.appendChild(host);
    root = createRoot(host);
  });

  afterEach(() => {
    act(() => {
      root.unmount();
    });
    host.remove();
  });

  it("stays collapsed without invoking scan and displays concise status badges", async () => {
    await act(async () => {
      root.render(
        React.createElement(VpnBypassAssistantPanel, {
          mode: "ech_force_direct",
          tunActive: true,
          echActive: true,
          vpnYielded: false,
        }),
      );
    });
    expect(host.querySelector('[data-testid="vpn-bypass-content"]')).toBeNull();
    expect(host.querySelector('[data-testid="vpn-bypass-badge"]')?.textContent).toBe("已绕过");
    expect(invokeMock).not.toHaveBeenCalled();

    await act(async () => {
      root.render(
        React.createElement(VpnBypassAssistantPanel, {
          mode: "ech_force_direct",
          tunActive: true,
          echActive: false,
          vpnYielded: true,
        }),
      );
    });
    expect(host.querySelector('[data-testid="vpn-bypass-badge"]')?.textContent).toBe("需放行");
    expect(invokeMock).not.toHaveBeenCalled();
  });

  it("renders read-only guides with no mutation buttons, rechecks route state, and copies snippets", async () => {
    invokeMock.mockImplementation(async (cmd: string) => {
      if (cmd === "scan_vpn_bypass_clients") return makeReport();
      throw new Error(`Unexpected invoke: ${cmd}`);
    });

    const bypassedSnapshot: EchDesktopSnapshot = {
      supported: true,
      mode: "ech_force_direct",
      active: true,
      listenPort: 12345,
      stickyIp: "104.20.16.234",
      proxyOrVpnActive: true,
      tunActive: true,
      httpProxy: "",
      routeIface: "en0",
      vpnYielded: false,
      echHandshakeCount: 3,
      lastEchAccepted: true,
      statusSubtitle: "",
      diagLine: "",
    };

    let recheckMock = vi.fn(async () => bypassedSnapshot);

    const renderPanel = (props: { echActive: boolean; vpnYielded: boolean }) =>
      root.render(
        React.createElement(VpnBypassAssistantPanel, {
          mode: "ech_force_direct",
          tunActive: true,
          echActive: props.echActive,
          vpnYielded: props.vpnYielded,
          onRecheckRoute: async () => {
            const next = await recheckMock();
            renderPanel({ echActive: next.active, vpnYielded: next.vpnYielded });
            return next;
          },
        }),
      );

    await act(async () => {
      renderPanel({ echActive: false, vpnYielded: true });
    });

    await act(async () => {
      host.querySelector<HTMLButtonElement>('[data-testid="vpn-bypass-toggle"]')?.click();
    });
    await flush();

    expect(invokeMock).toHaveBeenCalledWith("scan_vpn_bypass_clients");
    expect(host.querySelector('[data-testid="vpn-bypass-status"]')?.textContent).toBe(
      "直连被拦截，按步骤放行后点「重新检测」",
    );
    expect(host.textContent).toContain("FlClash");
    expect(host.textContent).toContain("v2rayN");
    expect(host.querySelector('[data-testid^="vpn-bypass-action-"]')).toBeNull();
    expect(host.textContent).not.toContain("一键添加绕过");
    expect(host.textContent).not.toContain("一键恢复");

    await act(async () => {
      host.querySelector<HTMLButtonElement>('[data-testid="vpn-bypass-copy-v2rayn"]')?.click();
    });
    await flush();
    expect(navigator.clipboard.writeText).toHaveBeenCalledWith('[{"outboundTag":"direct"}]');

    await act(async () => {
      host.querySelector<HTMLButtonElement>('[data-testid="vpn-bypass-copy-proc-flclash"]')?.click();
    });
    await flush();
    expect(navigator.clipboard.writeText).toHaveBeenCalledWith("lindo-desktop");

    await act(async () => {
      host.querySelector<HTMLButtonElement>('[data-testid="vpn-bypass-recheck"]')?.click();
    });
    await flush();

    expect(recheckMock).toHaveBeenCalledTimes(1);
    expect(host.querySelector('[data-testid="vpn-bypass-badge"]')?.textContent).toBe("已绕过");
    expect(host.querySelector('[data-testid="vpn-bypass-status"]')?.textContent).toBe(
      "直连已生效，无需配置",
    );
    expect(host.querySelector('[data-testid="vpn-bypass-notice"]')?.textContent).toBe("直连已生效");
    expect(invokeMock).not.toHaveBeenCalledWith("apply_vpn_bypass", expect.anything());
    expect(invokeMock).not.toHaveBeenCalledWith("restore_vpn_bypass", expect.anything());
  });
});
