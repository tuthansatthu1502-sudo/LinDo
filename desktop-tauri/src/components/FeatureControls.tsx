import { DiagnosticTimeRange } from "./DiagnosticTimeRange";
import { copyTextSafely } from "../lib/clipboard";
import { DiagnosticSendError, LINDO_AUTHOR_USERNAME, sendDiagnosticReport } from "../lib/api";
import {useEffect, useRef, useState, type MouseEvent as ReactMouseEvent, type ReactNode} from "react";
import {createPortal} from "react-dom";
import {destinations, featureMarkdown, readGuestChoice, writeGuestChoice, type Destination} from "../lib/guestAndLinks";
import {type DiagnosticHours, DESKTOP_APP_VERSION, saveDiagnostics, getDiagEntries, clearDiagEntries} from "../lib/diagnostics";
import {LinDoIcons as I} from "./LinDoIcons";

export function GuestWelcome({browse}:{browse:(saved:boolean)=>void}) {
  const [remember, setRemember] = useState(false);
  return <div className="flex w-full items-center justify-between gap-2 text-sm">
    <label className="flex min-h-11 cursor-pointer items-center gap-2 text-[var(--ink-secondary)]">
      <input type="checkbox" checked={remember} onChange={e=>setRemember(e.target.checked)}/>下次打开直接看帖
    </label>
    <button type="button" className="lindo-interactive min-h-11 px-2 text-[var(--active-chip-text)]"
      onClick={()=>{browse(writeGuestChoice(remember?"browse":"welcome"));}}>先逛逛</button>
  </div>;
}

export function GuestPreference() {
  const [on,setOn] = useState(()=>readGuestChoice()==="browse");
  const [error,setError] = useState(false);
  return <label className="lindo-hairline-b flex min-h-12 cursor-pointer items-center gap-3 px-5 py-2 text-sm">
    <I.User size={19}/><span className="grow">下次打开直接看帖
    <small className="block text-[var(--ink-secondary)]">{error?"保存失败，请重试":"仅在未登录时生效"}</small></span>
    <input type="checkbox" role="switch" checked={on} onChange={()=>{
      const ok=writeGuestChoice(on?"welcome":"browse");
      setError(!ok);
      if(ok)setOn(!on);
    }}/>
  </label>;
}

const featureIcons = {
  beta: I.Download, network: I.Globe, diagnostics: I.FileText,
  appearance: I.Layers, apps: I.AppsGrid, shortcuts: I.Terminal,
} satisfies Record<Destination["id"], typeof I.Download>;

export function FeaturePicker({select,selected}:{select:(markup:string)=>void;selected:()=>string}) {
  const [query,setQuery]=useState("");
  const [cursor,setCursor]=useState(0);
  const items=destinations.filter(d=>(d.path+" "+d.terms+" "+d.id).toLowerCase().includes(query.trim().toLowerCase()));
  const pick=(item:Destination)=>select(featureMarkdown(item,selected()));
  const box=useRef<HTMLDivElement>(null);
  useEffect(()=>{box.current?.querySelector('[aria-current=true]')?.scrollIntoView?.({block:"nearest"});},[cursor]);
  return <div ref={box} className="lindo-feature-picker">
    <div className="lindo-feature-search"><I.Search size={16}/>
    <input autoFocus type="search" placeholder="搜索功能" aria-label="搜索功能" value={query}
      onChange={e=>{setQuery(e.target.value);setCursor(0);}}
      onKeyDown={e=>{
        if(e.nativeEvent.isComposing || !items.length)return;
        if(["ArrowDown","ArrowUp","Enter"].includes(e.key)){
          e.preventDefault();e.stopPropagation();
          if(e.key==="Enter")pick(items[cursor]);
          else setCursor((cursor+(e.key==="ArrowDown"?1:-1)+items.length)%items.length);
        }
      }}/>
    </div>
    {items.map((item,i) => {
      const Icon = featureIcons[item.id];
      return <button type="button" key={item.id} aria-current={i === cursor}
        className="lindo-feature-row" onMouseDown={e => e.preventDefault()} onClick={() => pick(item)}>
        <Icon size={17}/><span>{item.path.split(" → ")[1]}</span>
        <small>{item.path.split(" → ")[0]}</small>
      </button>;
    })}
    {!items.length&&<p className="p-3">未找到对应功能</p>}
  </div>;
}

export function CopyFeature({id}:{id: Destination["id"]}) {
  const item=destinations.find(d=>d.id===id)!;
  const [menu,show]=useState(false);
  const [fallback,setFallback]=useState("");
  const [copied,setCopied]=useState(0);
  const trigger=useRef<HTMLButtonElement>(null);
  useEffect(()=>{if(copied){const t=setTimeout(()=>setCopied(0),1600);return ()=>clearTimeout(t);}},[copied]);
  async function copy(text:string){
    if (await copyTextSafely(text)) {setCopied(count=>count+1);show(false);trigger.current?.focus();}
    else {setFallback(text);}
  }
  return <>
    <button ref={trigger} type="button" title={"复制页面链接 · "+item.path+"（右键复制为 Markdown）"} aria-label={(copied ? "已复制 · " : "复制页面链接 · ")+item.path}
      className="lindo-interactive lindo-feature-icon" data-copied={copied > 0}
      onClick={e=>{e.stopPropagation();void copy(item.url);}} onContextMenu={e=>{e.preventDefault();e.stopPropagation();setFallback("");show(true);}}>
      {copied ? <I.Check size={17}/> : <I.Link size={17}/>}
    </button>
    {(menu||fallback)&&<FeatureFrame title={item.path} close={()=>{show(false);setFallback("");}}>
      {fallback?<input className="lindo-feature-fallback" aria-label="手动复制" readOnly value={fallback} autoFocus onFocus={e=>e.target.select()}/>:
        <div>
          <button type="button" className="lindo-feature-row" onClick={()=>copy(item.url)}><I.Link size={17}/>复制页面链接</button>
          <button type="button" className="lindo-feature-row" onClick={()=>copy(featureMarkdown(item))}><I.Code size={17}/>复制为 Markdown</button>
        </div>}
    </FeatureFrame>}
  </>;
}

export function FeatureFrame({
  title,
  heading,
  subtitle,
  close,
  children,
  id,
  compact = false,
  headerActions,
}: {
  compact?: boolean;
  title: string;
  heading?: string;
  subtitle?: string;
  close: () => void;
  children: ReactNode;
  id?: Destination["id"];
  headerActions?: ReactNode;
}) {
  const dialog=useRef<HTMLDialogElement>(null);
  const backdropDown=useRef(false);
  useEffect(()=>{
    const node=dialog.current;
    node?.showModal?.();
    node?.focus?.();
    return ()=>node?.close?.();
  },[]);
  const isBackdropHit=(e:ReactMouseEvent<HTMLDialogElement>)=>{
    if(e.target!==e.currentTarget)return false;
    const rect=e.currentTarget.getBoundingClientRect();
    if(rect.width>0&&rect.height>0){
      return e.clientX<rect.left||e.clientX>rect.right||e.clientY<rect.top||e.clientY>rect.bottom;
    }
    return true;
  };
  const visibleTitle = heading ?? (id ? title.split(" → ").at(-1) : title);
  return createPortal(<dialog ref={dialog} tabIndex={-1} aria-label={title} onCancel={e=>{e.preventDefault();close();}}
    onMouseDown={e=>{backdropDown.current=isBackdropHit(e);}}
    onClick={e=>{
      e.stopPropagation();
      const fromBackdrop=backdropDown.current;
      backdropDown.current=false;
      if(!isBackdropHit(e))return;
      const rect=e.currentTarget.getBoundingClientRect();
      if((rect.width===0&&rect.height===0)||fromBackdrop)close();
    }}
    className={"lindo-settings-confirm" + (id === "shortcuts" ? " lindo-feature-wide" : "")}>
    <header className="lindo-settings-confirm-header">
      <strong className="min-w-0 grow truncate text-[14.5px] font-semibold">{visibleTitle}</strong>
      <div className="flex shrink-0 items-center gap-0.5">
        {headerActions}
        {id && <CopyFeature id={id}/>}
        {!compact && (
          <button type="button" title="关闭" aria-label="关闭" className="lindo-interactive lindo-feature-icon" onClick={close}>
            <I.Close size={16}/>
          </button>
        )}
      </div>
    </header>
    <div className="lindo-settings-confirm-body">
      {subtitle && <p className="mb-3 text-[12.5px] leading-relaxed" style={{ color: "var(--ink-secondary)" }}>{subtitle}</p>}
      {children}
    </div>
  </dialog>,document.body);
}

type ExportProps = {
  authorized: boolean;
  user?: string;
  onChat?: (channel: number) => void;
};

export function DiagnosticExportModal({
  authorized,
  user,
  version,
  onChat,
  notify,
  onClose,
}: ExportProps & {
  version?: string;
  notify?: (text: string) => void;
  onClose: () => void;
}) {
  const [hours, setHours] = useState<DiagnosticHours>(0);
  const canSend = Boolean(onChat && authorized && user?.trim() && user !== "linuxdo_user");
  const [share, setShare] = useState(canSend);
  const [busy, setBusy] = useState(false);
  const [confirmClear, setConfirmClear] = useState(false);
  const [localNotice, setLocalNotice] = useState<string | null>(null);
  const [hasEntries, setHasEntries] = useState(() => getDiagEntries("ALL").length > 0);
  const running = useRef(false);
  const mounted = useRef(false);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  useEffect(() => {
    setShare(canSend);
  }, [canSend]);

  const safeClose = () => {
    if (!running.current) onClose();
  };

  const confirm = async () => {
    if (running.current) return;
    running.current = true;
    setBusy(true);
    setLocalNotice(null);
    let saved = false;
    try {
      const report = await saveDiagnostics(version || DESKTOP_APP_VERSION, authorized, user, hours);
      if (!report.path) throw new Error("未保存");
      saved = true;
      if (canSend && share && user && onChat) {
        const id = await sendDiagnosticReport(user, report);
        if (mounted.current) {
          onClose();
          onChat(id);
        }
      } else if (mounted.current) {
        const text = "已导出 " + report.path.split(/[/\\]/).pop();
        notify?.(text);
        onClose();
      }
    } catch (err) {
      const msg = typeof err === "string" ? err : err instanceof Error ? err.message : String(err || "");
      if (!saved && msg.trim().toUpperCase() === "CANCELLED") {
        // User cancelled file save dialog
      } else if (mounted.current) {
        const errText = !saved ? "导出失败，请重试" : err instanceof DiagnosticSendError ? err.notice : "已导出到本地，未发送";
        notify?.(errText);
        setLocalNotice(errText);
      }
    } finally {
      running.current = false;
      if (mounted.current) setBusy(false);
    }
  };

  return (
    <FeatureFrame
      id="diagnostics"
      title="导出诊断日志"
      subtitle="选择时间范围导出运行日志用于排查异常，导出时会自动剔除 Cookie、Token 等隐私信息。"
      close={safeClose}
      headerActions={
        hasEntries ? (
          <button
            type="button"
            disabled={busy}
            aria-label="清空诊断日志"
            title="清空本地日志"
            onClick={() => setConfirmClear((v) => !v)}
            className="lindo-interactive lindo-feature-icon"
          >
            <I.Trash size={15.5} />
          </button>
        ) : undefined
      }
    >
      {confirmClear && (
        <div
          className="mb-3 flex items-center justify-between gap-2 rounded-lg px-3 py-2 text-[12px]"
          style={{
            backgroundColor: "var(--subtle-surface)",
            color: "var(--ink-secondary)",
          }}
        >
          <span>清空本地已记录的日志？不影响账号与草稿。</span>
          <div className="flex shrink-0 items-center gap-1.5">
            <button
              type="button"
              onClick={() => setConfirmClear(false)}
              className="lindo-interactive rounded px-2 py-0.5 text-[11.5px] cursor-pointer"
              style={{ color: "var(--ink-tertiary)" }}
            >
              取消
            </button>
            <button
              type="button"
              onClick={() => {
                clearDiagEntries();
                setConfirmClear(false);
                setHasEntries(false);
                setLocalNotice("已清空本地日志");
                notify?.("已清空本地日志");
              }}
              className="lindo-interactive rounded px-2 py-0.5 text-[11.5px] font-semibold cursor-pointer"
              style={{ color: "#EF4444" }}
            >
              确认清空
            </button>
          </div>
        </div>
      )}

      <DiagnosticTimeRange hours={hours} onChange={setHours} disabled={busy} />

      {canSend && (
        <label className="lindo-settings-check">
          <input
            type="checkbox"
            checked={share}
            disabled={busy}
            onChange={(e) => setShare(e.target.checked)}
          />
          <span>同时发送给 @{LINDO_AUTHOR_USERNAME}</span>
        </label>
      )}

      {localNotice && (
        <p role="status" className="mt-2.5 text-[12px]" style={{ color: "var(--ink-secondary)" }}>
          {localNotice}
        </p>
      )}

      <div className="lindo-settings-actions">
        <button type="button" className="lindo-settings-button" disabled={busy} onClick={safeClose}>
          取消
        </button>
        <button type="button" className="lindo-settings-button is-primary" disabled={busy} onClick={confirm}>
          {busy ? "正在导出…" : canSend && share ? "导出并发送" : "导出"}
        </button>
      </div>
    </FeatureFrame>
  );
}

export function DiagnosticExportButton({authorized, user, onChat, notify, label, className, version}:
  ExportProps & {notify:(text:string)=>void; label:string; className:string; version?:string}) {
  const [show, setShow] = useState(false);
  return <>
    <button type="button" className={className} onClick={() => setShow(true)}>
      <I.Download size={16}/>{label}
    </button>
    {show && (
      <DiagnosticExportModal
        authorized={authorized}
        user={user}
        version={version}
        onChat={onChat}
        notify={notify}
        onClose={() => setShow(false)}
      />
    )}
  </>;
}

export function DiagnosticEntry(props: ExportProps) {
  const [notice,setNotice]=useState("");
  return <div className="text-sm">
    <p className="text-[12.5px] leading-relaxed" style={{ color: "var(--ink-secondary)" }}>
      导出本地运行日志用于问题排查，已自动过滤 Cookie、Token 等隐私信息。
    </p>
    <DiagnosticExportButton key={props.authorized ? props.user : ""} {...props} notify={setNotice} label="导出日志"
      className="lindo-settings-button is-primary mt-3.5"/>
    {notice && <p role="status" className="mt-2 text-[12px]" style={{ color: "var(--ink-secondary)" }}>{notice}</p>}
  </div>;
}
