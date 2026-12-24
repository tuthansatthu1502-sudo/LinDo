import { useCallback, useEffect, useRef, useState } from "react";
import { scanVpnBypassClients } from "../lib/api";
import { copyTextSafely } from "../lib/clipboard";
import type {
  EchDesktopSnapshot,
  VpnBypassScanReport,
  VpnClientEntry,
} from "../lib/types";
import { LinDoIcons } from "./LinDoIcons";

type VpnBypassRouteState = "BYPASSED" | "BLOCKED" | "PROXY_MODE" | "NO_VPN";

function resolveRouteState({
  mode,
  echActive,
  tunActive,
  vpnYielded,
}: {
  mode: string;
  echActive: boolean;
  tunActive: boolean;
  vpnYielded: boolean;
}): VpnBypassRouteState {
  if (vpnYielded || (tunActive && mode === "ech_force_direct" && !echActive)) {
    return "BLOCKED";
  }
  if (tunActive && mode === "ech_force_direct" && echActive) {
    return "BYPASSED";
  }
  if (tunActive && mode !== "ech_force_direct") {
    return "PROXY_MODE";
  }
  return "NO_VPN";
}

export function VpnBypassAssistantPanel({
  mode = "ech_force_direct",
  echActive = false,
  tunActive = false,
  vpnYielded = false,
  initiallyOpen = false,
  onRecheckRoute,
}: {
  mode?: string;
  echActive?: boolean;
  tunActive?: boolean;
  vpnYielded?: boolean;
  initiallyOpen?: boolean;
  onRecheckRoute?: () => Promise<EchDesktopSnapshot | null>;
}) {
  const [open, setOpen] = useState(initiallyOpen);
  const [loading, setLoading] = useState(false);
  const [rechecking, setRechecking] = useState(false);
  const [report, setReport] = useState<VpnBypassScanReport | null>(null);
  const [notice, setNotice] = useState<{
    tone: "ok" | "warn" | "error";
    text: string;
  } | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);
  const mountedRef = useRef(true);
  const recheckingRef = useRef(false);
  const lastFocusRecheckAtRef = useRef(0);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  useEffect(() => {
    if (!copiedKey) return;
    const t = window.setTimeout(() => setCopiedKey(null), 1800);
    return () => window.clearTimeout(t);
  }, [copiedKey]);

  const effectiveTunActive = tunActive || report?.tunActive === true;
  const routeState = resolveRouteState({
    mode,
    echActive,
    tunActive: effectiveTunActive,
    vpnYielded,
  });

  const runScan = useCallback(async () => {
    setLoading(true);
    try {
      const next = await scanVpnBypassClients();
      if (mountedRef.current) {
        setReport(next);
      }
      return next;
    } catch (err) {
      if (mountedRef.current) {
        setNotice({
          tone: "error",
          text: err instanceof Error ? err.message : "检测本地代理客户端失败",
        });
      }
      return null;
    } finally {
      if (mountedRef.current) {
        setLoading(false);
      }
    }
  }, []);

  const runRecheck = useCallback(async () => {
    if (recheckingRef.current) return;
    recheckingRef.current = true;
    setRechecking(true);
    try {
      const [routeSnap, nextReport] = await Promise.all([
        onRecheckRoute ? onRecheckRoute().catch(() => null) : Promise.resolve(null),
        scanVpnBypassClients().catch(() => null),
      ]);
      if (!mountedRef.current) return;
      if (nextReport) {
        setReport(nextReport);
      }
      const nextMode = routeSnap?.mode ?? mode;
      const nextEchActive = routeSnap?.active ?? echActive;
      const nextTunActive = (routeSnap?.tunActive ?? tunActive) || nextReport?.tunActive === true;
      const nextYielded = routeSnap?.vpnYielded ?? vpnYielded;
      const latestState = resolveRouteState({
        mode: nextMode,
        echActive: nextEchActive,
        tunActive: nextTunActive,
        vpnYielded: nextYielded,
      });
      if (latestState === "BYPASSED" || (!nextTunActive && nextMode === "ech_force_direct" && nextEchActive)) {
        setNotice({ tone: "ok", text: "直连已生效" });
      } else if (latestState === "BLOCKED") {
        setNotice({ tone: "warn", text: "仍被拦截，请放行并重连代理" });
      } else {
        setNotice({ tone: "ok", text: "状态已更新" });
      }
    } finally {
      recheckingRef.current = false;
      if (mountedRef.current) {
        setRechecking(false);
      }
    }
  }, [echActive, mode, onRecheckRoute, tunActive, vpnYielded]);

  useEffect(() => {
    if (open && !report && !loading) {
      void runScan();
    }
  }, [open, report, loading, runScan]);

  useEffect(() => {
    if (!open) return;
    const onFocus = () => {
      const now = Date.now();
      if (now - lastFocusRecheckAtRef.current < 1500) return;
      lastFocusRecheckAtRef.current = now;
      void runRecheck();
    };
    window.addEventListener("focus", onFocus);
    return () => window.removeEventListener("focus", onFocus);
  }, [open, runRecheck]);

  const handleCopy = async (key: string, text: string, label: string) => {
    const ok = await copyTextSafely(text);
    if (!mountedRef.current) return;
    if (ok) {
      setCopiedKey(key);
      setNotice({ tone: "ok", text: `已复制${label}` });
    } else {
      setNotice({ tone: "error", text: `复制${label}失败，请手动复制` });
    }
  };

  const badgeSpec =
    routeState === "BYPASSED"
      ? { label: "已绕过", bg: "var(--solved-bg)", color: "var(--solved-fg)" }
      : routeState === "BLOCKED"
        ? {
            label: "需放行",
            bg: "color-mix(in srgb, var(--accent) 16%, transparent)",
            color: "var(--accent)",
          }
        : routeState === "PROXY_MODE"
          ? { label: "走代理", bg: "var(--card-surface)", color: "var(--ink-tertiary)" }
          : null;

  const statusLine =
    routeState === "BYPASSED"
      ? "直连已生效，无需配置"
      : routeState === "BLOCKED"
        ? "直连被拦截，按步骤放行后点「重新检测」"
        : routeState === "PROXY_MODE"
          ? "当前走代理模式，切回「内部默认」可直连"
          : `未开启 TUN · 进程 ${report?.processName ?? "lindo-desktop"}`;

  const statusColor =
    routeState === "BYPASSED"
      ? "var(--solved-fg)"
      : routeState === "BLOCKED"
        ? "var(--accent)"
        : "var(--ink-secondary)";

  const noticeColor =
    notice?.tone === "ok"
      ? "var(--solved-fg)"
      : notice?.tone === "warn"
        ? "var(--accent)"
        : "var(--error-fg)";
  const noticeBg =
    notice?.tone === "ok"
      ? "var(--solved-bg)"
      : notice?.tone === "warn"
        ? "color-mix(in srgb, var(--accent) 12%, transparent)"
        : "color-mix(in srgb, var(--error-fg) 10%, transparent)";

  return (
    <div
      data-testid="vpn-bypass-panel"
      className="mt-2 rounded-xl overflow-hidden"
      style={{
        backgroundColor: "var(--subtle-surface)",
        border: "0.5px solid var(--hairline)",
      }}
    >
      <button
        type="button"
        data-testid="vpn-bypass-toggle"
        onClick={() => setOpen((v) => !v)}
        className="lindo-interactive flex w-full min-w-0 items-center justify-between gap-2 overflow-hidden px-3 py-2 text-left text-[12px] font-medium cursor-pointer"
        style={{ color: "var(--ink-primary)" }}
      >
        <span className="inline-flex min-w-0 flex-1 items-center gap-1.5 overflow-hidden">
          <LinDoIcons.ShieldCheck size={13.5} className="shrink-0" style={{ color: "var(--ink-secondary)" }} />
          <span className="truncate">VPN / 代理绕过助手</span>
          {badgeSpec && (
            <span
              data-testid="vpn-bypass-badge"
              className="shrink-0 rounded px-1.5 py-0.5 text-[10px] font-semibold whitespace-nowrap"
              style={{
                backgroundColor: badgeSpec.bg,
                color: badgeSpec.color,
              }}
            >
              {badgeSpec.label}
            </span>
          )}
        </span>
        <span className="shrink-0 text-[11px] whitespace-nowrap" style={{ color: "var(--ink-tertiary)" }}>
          {open ? "收起" : "展开"}
        </span>
      </button>

      {open && (
        <div
          data-testid="vpn-bypass-content"
          className="space-y-2.5 px-3 pb-3 pt-2 text-[11.5px] leading-relaxed"
          style={{ borderTop: "0.5px solid var(--hairline)" }}
        >
          <div className="flex min-w-0 items-center justify-between gap-2">
            <span
              data-testid="vpn-bypass-status"
              className="min-w-0 flex-1"
              style={{ color: statusColor }}
            >
              {loading && !report ? "正在检测本地代理客户端…" : statusLine}
            </span>
            <button
              type="button"
              data-testid="vpn-bypass-recheck"
              disabled={rechecking}
              onClick={() => void runRecheck()}
              className="lindo-interactive inline-flex shrink-0 min-w-0 items-center gap-1 overflow-hidden rounded-md px-2 py-1 text-[11px] font-medium whitespace-nowrap cursor-pointer disabled:opacity-50"
              style={{
                backgroundColor: "var(--card-surface)",
                border: "0.5px solid var(--hairline)",
                color: "var(--ink-secondary)",
              }}
            >
              <LinDoIcons.Refresh size={11} className="shrink-0" />
              <span className="truncate">{rechecking ? "检测中…" : "重新检测"}</span>
            </button>
          </div>

          {notice && (
            <div
              role="status"
              data-testid="vpn-bypass-notice"
              className="rounded-lg px-2.5 py-1.5 text-[11.5px]"
              style={{ backgroundColor: noticeBg, color: noticeColor }}
            >
              {notice.text}
            </div>
          )}

          {!loading && report && report.clients.length === 0 && (
            <div
              className="rounded-lg px-2.5 py-2 text-[11.5px]"
              style={{
                backgroundColor: "var(--card-surface)",
                border: "0.5px solid var(--hairline)",
                color: "var(--ink-secondary)",
              }}
            >
              未检测到常见代理客户端，可复制下方通用规则手动放行。
            </div>
          )}

          {report && report.clients.length > 0 && (
            <div className="space-y-2">
              {report.clients.map((client: VpnClientEntry) => {
                const copyRuleId = `client-${client.id}`;
                const copyProcId = `proc-${client.id}`;
                return (
                  <div
                    key={client.id}
                    data-testid={`vpn-client-${client.id}`}
                    className="rounded-lg p-2.5 space-y-1.5"
                    style={{
                      backgroundColor: "var(--card-surface)",
                      border: "0.5px solid var(--hairline)",
                    }}
                  >
                    <div className="flex min-w-0 flex-wrap items-center gap-1.5">
                      <span className="min-w-0 truncate font-semibold" style={{ color: "var(--ink-primary)" }}>
                        {client.name}
                      </span>
                      {client.running && (
                        <span
                          className="shrink-0 rounded px-1.5 py-0.5 text-[10px] font-medium whitespace-nowrap"
                          style={{ backgroundColor: "var(--solved-bg)", color: "var(--solved-fg)" }}
                        >
                          运行中
                        </span>
                      )}
                      {client.bypassApplied && (
                        <span
                          className="shrink-0 rounded px-1.5 py-0.5 text-[10px] font-medium whitespace-nowrap"
                          style={{
                            backgroundColor: "color-mix(in srgb, var(--accent) 16%, transparent)",
                            color: "var(--accent)",
                          }}
                        >
                          含直连规则
                        </span>
                      )}
                    </div>

                    <div className="text-[11px]" style={{ color: "var(--ink-secondary)" }}>
                      {client.statusNote}
                    </div>

                    {client.configPath && (
                      <div
                        className="truncate text-[10.5px] font-mono"
                        title={client.configPath}
                        style={{ color: "var(--ink-tertiary)" }}
                      >
                        {client.configPath}
                      </div>
                    )}

                    {client.guideSteps.length > 0 && (
                      <ol className="list-decimal space-y-0.5 pl-4 text-[11px]" style={{ color: "var(--ink-secondary)" }}>
                        {client.guideSteps.map((step, idx) => (
                          <li key={idx}>{step}</li>
                        ))}
                      </ol>
                    )}

                    <div className="flex min-w-0 flex-wrap items-center gap-1.5 pt-0.5">
                      <button
                        type="button"
                        data-testid={`vpn-bypass-copy-${client.id}`}
                        onClick={() =>
                          void handleCopy(copyRuleId, client.ruleSnippet, `${client.name} 规则`)
                        }
                        className="lindo-interactive inline-flex min-w-0 max-w-full items-center justify-center gap-1 overflow-hidden rounded-md px-2.5 py-1.5 text-[11.5px] font-medium whitespace-nowrap cursor-pointer"
                        style={{
                          backgroundColor: "var(--active-chip-bg)",
                          color: "var(--active-chip-text)",
                        }}
                      >
                        <LinDoIcons.Copy size={11.5} className="shrink-0" />
                        <span className="truncate">
                          {copiedKey === copyRuleId ? "已复制" : "复制规则"}
                        </span>
                      </button>
                      <button
                        type="button"
                        data-testid={`vpn-bypass-copy-proc-${client.id}`}
                        onClick={() =>
                          void handleCopy(copyProcId, report.processName, "进程名")
                        }
                        className="lindo-interactive inline-flex min-w-0 max-w-full items-center justify-center gap-1 overflow-hidden rounded-md px-2.5 py-1.5 text-[11.5px] font-medium whitespace-nowrap cursor-pointer"
                        style={{
                          backgroundColor: "var(--subtle-surface)",
                          border: "0.5px solid var(--hairline)",
                          color: "var(--ink-secondary)",
                        }}
                      >
                        <LinDoIcons.Copy size={11.5} className="shrink-0" />
                        <span className="truncate">
                          {copiedKey === copyProcId ? "已复制" : "复制进程名"}
                        </span>
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {report && (
            <div className="space-y-1.5 pt-1" style={{ borderTop: "0.5px solid var(--hairline)" }}>
              <div className="text-[10.5px]" style={{ color: "var(--ink-tertiary)" }}>
                通用规则快捷复制：
              </div>
              <div className="grid grid-cols-2 gap-1.5">
                {[
                  { key: "proc", label: "进程名", text: report.processName },
                  { key: "clash", label: "Clash 规则", text: report.genericClashSnippet },
                  { key: "v2rayn", label: "v2rayN 规则", text: report.genericV2raynSnippet },
                  { key: "singbox", label: "Sing-box 规则", text: report.genericSingboxSnippet },
                ].map((item) => (
                  <button
                    key={item.key}
                    type="button"
                    data-testid={`vpn-bypass-generic-${item.key}`}
                    onClick={() => void handleCopy(`gen-${item.key}`, item.text, item.label)}
                    className="lindo-interactive flex min-w-0 items-center justify-center gap-1 overflow-hidden rounded-md px-2 py-1.5 text-[11px] font-medium whitespace-nowrap cursor-pointer"
                    style={{
                      backgroundColor: "var(--card-surface)",
                      border: "0.5px solid var(--hairline)",
                      color: "var(--ink-secondary)",
                    }}
                  >
                    <LinDoIcons.Copy size={11} className="shrink-0" />
                    <span className="truncate">
                      {copiedKey === `gen-${item.key}` ? "已复制" : item.label}
                    </span>
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
