import React, { useLayoutEffect, useRef } from "react";
import type { MentionUserCandidate } from "../lib/types";
import { AvatarWithFlair } from "./SecondaryScreens";

interface MentionSuggestionsProps {
  editor: React.RefObject<HTMLTextAreaElement | null>;
  start: number;
  end: number;
  id: string;
  items: MentionUserCandidate[];
  active: number;
  loading?: boolean;
  query?: string;
  onChoose: (index: number) => void;
}

export function MentionSuggestions({
  editor,
  start,
  end,
  id,
  items,
  active,
  loading = false,
  query = "",
  onChoose,
}: MentionSuggestionsProps) {
  const menu = useRef<HTMLDivElement>(null);

  useLayoutEffect(() => {
    const field = editor.current;
    const list = menu.current;
    if (!field || !list || !list.parentElement) return;
    // A textarea exposes selection offsets but no rectangles. Lay out the same text
    // at its actual content width so wrapped lines, tabs and proportional fonts match.
    const mirror = document.createElement("div");
    mirror.setAttribute("aria-hidden", "true");
    mirror.style.cssText = "position:absolute;top:0;left:0;height:0;overflow:hidden;visibility:hidden;pointer-events:none;box-sizing:border-box";
    if (end > field.value.length || start < 0 || start >= end) return;
    const text = document.createTextNode(field.value);
    mirror.append(text);
    list.parentElement.append(mirror);
    const range = document.createRange();
    let scrollRafId = 0;
    const syncMirrorStyle = () => {
      if (!field.clientWidth || !field.clientHeight) return;
      const style = getComputedStyle(field);
      for (const key of ["font-family", "font-size", "font-weight", "font-style", "font-stretch", "font-kerning",
        "font-feature-settings", "font-variation-settings", "letter-spacing", "word-spacing", "line-height", "text-align", "text-indent", "text-transform",
        "direction", "tab-size", "white-space", "overflow-wrap", "word-break",
        "padding-top", "padding-right", "padding-bottom", "padding-left"]) {
        mirror.style.setProperty(key, style.getPropertyValue(key));
      }
      mirror.style.width = field.clientWidth + "px";
    };
    const positionMenu = () => {
      if (!field.clientWidth || !field.clientHeight) return;
      const origin = mirror.getBoundingClientRect();
      const glyph = (offset: number) => {
        range.setStart(text, offset);
        range.setEnd(text, offset + 1);
        const rect = range.getBoundingClientRect();
        return { x: rect.left - origin.left - field.scrollLeft, y: rect.top - origin.top - field.scrollTop, height: rect.height };
      };
      let anchor = glyph(start);
      const visible = (p: typeof anchor) => p.y + p.height > 0 && p.y < field.clientHeight;
      if (!visible(anchor)) anchor = glyph(end - 1);
      if (!visible(anchor)) {
        list.style.visibility = "hidden";
        return;
      }
      const width = Math.min(250, field.clientWidth - 8);
      list.style.width = width + "px";
      const below = field.clientHeight - anchor.y - anchor.height - 6;
      const above = anchor.y - 6;
      const up = below < list.scrollHeight + 2 && above > below;
      list.style.maxHeight = Math.max(0, up ? above : below) + "px";
      list.style.left = (field.offsetLeft + field.clientLeft + Math.max(4, Math.min(anchor.x, field.clientWidth - width - 4))) + "px";
      list.style.top = (field.offsetTop + field.clientTop + (up ? above - list.offsetHeight : anchor.y + anchor.height + 6)) + "px";
      list.style.visibility = "visible";
    };
    const measure = () => {
      syncMirrorStyle();
      positionMenu();
    };
    const onScroll = () => {
      if (scrollRafId !== 0) return;
      scrollRafId = requestAnimationFrame(() => {
        scrollRafId = 0;
        positionMenu();
      });
    };
    measure();
    const resize = new ResizeObserver(measure);
    resize.observe(field);
    field.addEventListener("scroll", onScroll, { passive: true });
    return () => {
      if (scrollRafId !== 0) cancelAnimationFrame(scrollRafId);
      resize.disconnect();
      field.removeEventListener("scroll", onScroll);
      mirror.remove();
    };
  }, [editor, start, end, items, loading, query]);

  useLayoutEffect(() => {
    const list = menu.current;
    const row = list?.children[active] as HTMLElement | undefined;
    if (!list || !row) return;
    if (row.offsetTop < list.scrollTop) list.scrollTop = row.offsetTop;
    else if (row.offsetTop + row.offsetHeight > list.scrollTop + list.clientHeight) {
      list.scrollTop = row.offsetTop + row.offsetHeight - list.clientHeight;
    }
  }, [active, items]);

  return (
    <div ref={menu} id={id} role="listbox" aria-label="提及成员"
      className="absolute z-30 overflow-y-auto overscroll-contain rounded-xl p-1 shadow-lg lindo-scroll"
      style={{ visibility: "hidden", backgroundColor: "var(--card-surface)", border: "1px solid var(--hairline)" }}>
      {items.length > 0 ? (
        items.map((user, index) => (
          <button type="button" role="option" id={id + "-" + index} aria-selected={index === active}
            key={(user.isGroup ? "group:" : "user:") + user.username} tabIndex={-1}
            onMouseDown={event => event.preventDefault()} onClick={() => onChoose(index)}
            className="flex w-full cursor-pointer items-center gap-2 rounded-lg px-2 py-1.5 text-left text-[12.5px] hover:brightness-110"
            style={{ backgroundColor: index === active ? "var(--active-chip-bg)" : undefined, color: index === active ? "var(--active-chip-text)" : "var(--ink-primary)" }}>
            <span aria-hidden="true"><AvatarWithFlair username={user.username} avatarTemplate={user.avatarTemplate} sizePx={22} /></span>
            <span className="truncate font-medium">@{user.username}</span>
            {user.name && user.name !== user.username && <span className="truncate text-[11.5px]" style={{ color: "var(--ink-tertiary)" }}>{user.name}</span>}
          </button>
        ))
      ) : (
        <div className="px-2.5 py-2 text-[12px]" style={{ color: "var(--ink-tertiary)" }}>
          {loading
            ? "正在查找成员..."
            : query
              ? `未找到匹配「@${query}」的成员`
              : "继续输入用户名或昵称搜索成员"}
        </div>
      )}
    </div>
  );
}
