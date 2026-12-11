import { useDeferredValue, useMemo, useState, type ReactNode } from "react";
import { useImeSearchInput } from "../lib/imeSearch";
import { emojiMatchesQuery, sortedEmojiGroups } from "../lib/siteEmojiPacks";
import type { CustomEmojiItem } from "../lib/types";

interface Props {
  items: CustomEmojiItem[];
  onSelect: (item: CustomEmojiItem) => void;
  disabled?: boolean;
  selectedName?: string | null;
  quick?: ReactNode;
}

const pageSize = 64;

export function SiteEmojiPicker({ items, onSelect, disabled, selectedName, quick }: Props) {
  const [group, setGroup] = useState<string | null>(null);
  const [showQuick, setShowQuick] = useState(!!quick);
  const queryInput = useImeSearchInput("");
  const deferredQuery = useDeferredValue(queryInput.committedValue);
  const [limit, setLimit] = useState(pageSize);
  const groups = useMemo(() => sortedEmojiGroups(items), [items]);
  const needle = deferredQuery.trim().toLowerCase().replace(/^:|:$/g, "");
  const matches = useMemo(() => items.filter(item =>
    (!group || item.group === group) && (!needle || emojiMatchesQuery(item, needle))
  ), [items, group, needle]);

  const pill = (label: string, nextGroup: string | null, quickTab = false) => {
    const active = quickTab === showQuick && group === nextGroup;
    return (
      <button key={quickTab ? "quick" : nextGroup === null ? "all" : "group:" + nextGroup}
        type="button" aria-pressed={active}
        onClick={() => {
          setGroup(nextGroup);
          setShowQuick(quickTab);
          queryInput.setDirect("");
          setLimit(pageSize);
        }}
        className="shrink-0 rounded-full px-2 py-1 text-[11px]"
        style={active ? { backgroundColor: "var(--active-chip-bg)", color: "var(--active-chip-text)" } : { color: "var(--ink-secondary)" }}>
        {label}
      </button>
    );
  };

  return (
    <div className="min-w-0 space-y-1.5">
      <input type="search" aria-label="搜索站内表情" placeholder="搜索表情名称或分组"
        {...queryInput.inputProps}
        onChange={event => {
          queryInput.inputProps.onChange(event);
          setGroup(null);
          setShowQuick(false);
          setLimit(pageSize);
        }}
        onCompositionEnd={event => {
          queryInput.inputProps.onCompositionEnd(event);
          setGroup(null);
          setShowQuick(false);
          setLimit(pageSize);
        }}
        className="h-7 w-full rounded-md px-2 text-xs"
        style={{ backgroundColor: "var(--canvas)", color: "var(--ink-primary)", border: "0.5px solid var(--hairline)" }} />
      <div role="group" aria-label="表情分组" className="flex gap-1 overflow-x-auto lindo-scroll">
        {quick && pill("常用", null, true)}
        {pill("全部", null)}
        {groups.map(label => pill(label, label))}
      </div>
      {showQuick ? quick : (
        <div key={JSON.stringify([group, needle])} className="flex max-h-36 flex-wrap gap-1 overflow-y-auto lindo-scroll">
          {matches.slice(0, limit).map(item => (
            <button key={item.name} type="button" disabled={disabled} title={`:${item.name}:`}
              aria-label={`:${item.name}:`} aria-pressed={selectedName == null ? undefined : selectedName === item.name}
              onClick={() => onSelect(item)}
              className="lindo-interactive flex h-7 w-7 items-center justify-center rounded-md disabled:opacity-35"
              style={selectedName === item.name ? { backgroundColor: "var(--active-chip-bg)" } : undefined}>
              <img src={item.url} alt="" loading="lazy" className="h-5 w-5 object-contain" />
            </button>
          ))}
          {matches.length > limit && <button type="button" className="w-full py-1 text-xs" onClick={() => setLimit(limit + pageSize)}>显示更多表情</button>}
          {!matches.length && <span className="p-1 text-xs" style={{ color: "var(--ink-tertiary)" }}>未找到匹配的站内表情</span>}
        </div>
      )}
    </div>
  );
}
