import { useId, useState, type ComponentType, type PointerEvent } from "react";
import { LinDoIcons } from "./LinDoIcons";
import {
  defaultDiscoverSectionOrder,
  defaultNavOrder,
  discoverSectionLabels,
  discoverSectionOrder,
  moveOrderItem,
  navigationOrder,
  navLabels,
  type NavItem,
} from "../lib/customization";
import type { DiscoverSectionId } from "../lib/types";

type OrderIconComponent = ComponentType<{ size?: number }>;

const navIcons: Record<NavItem, OrderIconComponent> = {
  HOME: LinDoIcons.Home, DISCOVER: LinDoIcons.Compass, PUBLISH: LinDoIcons.Plus,
  MESSAGES: LinDoIcons.Bell, SEARCH: LinDoIcons.Search, PROFILE: LinDoIcons.User,
};

const discoverSectionIcons: Record<DiscoverSectionId, OrderIconComponent> = {
  "hot-topics": LinDoIcons.Flame,
  categories: LinDoIcons.AppsGrid,
  tags: LinDoIcons.FaTag,
  ecosystem: LinDoIcons.Globe,
};

interface SortDrag {
  from: number;
  pointer: number;
  startY: number;
  height: number;
  offset: number;
}

function SortableOrderSettings<T extends string>({
  icon,
  title,
  listAriaLabel,
  order,
  defaultOrder,
  labels,
  icons,
  itemDataAttr,
  hideDivider,
  onChange,
}: {
  icon: React.ReactNode;
  title: string;
  listAriaLabel: string;
  order: T[];
  defaultOrder: readonly T[];
  labels: Record<T, string>;
  icons: Record<T, OrderIconComponent>;
  itemDataAttr: "nav" | "discover";
  hideDivider?: boolean;
  onChange: (order: T[]) => void;
}) {
  const summaryId = useId();
  const [expanded, setExpanded] = useState(false);
  const [drag, setDrag] = useState<SortDrag | null>(null);
  const slot = drag ? drag.from + drag.offset / drag.height : -1;
  const preview = drag ? moveOrderItem(order, drag.from, Math.round(slot)) : order;
  const isCustomOrder = order.some((id, idx) => id !== defaultOrder[idx]);

  function offsetAt(e: PointerEvent, current: SortDrag) {
    return Math.max(-current.from * current.height, Math.min(
      (order.length - 1 - current.from) * current.height, e.clientY - current.startY
    ));
  }

  return <div className="lindo-custom-nav">
    <button
      type="button"
      className="lindo-interactive flex min-h-[48px] w-full items-center justify-between gap-3 px-5 py-2.5 text-left cursor-pointer"
      aria-label={title}
      aria-describedby={summaryId}
      aria-expanded={expanded}
      onClick={() => { setDrag(null); setExpanded(!expanded); }}
    >
      <span className="flex items-center gap-3.5 text-[14.5px]" style={{ color: "var(--ink-primary)" }}>
        <span className="inline-flex shrink-0" style={{ color: "var(--ink-secondary)" }}>{icon}</span>
        <span>{title}</span>
      </span>
      <span className="flex min-w-0 items-center gap-2 text-[13px]" style={{ color: "var(--ink-tertiary)" }}>
        <span id={summaryId} className="max-w-[200px] truncate">
          {expanded ? "拖动排序" : order.map(id => labels[id]).join(" · ")}
        </span>
        {expanded ? <LinDoIcons.ChevronUp size={14} /> : <LinDoIcons.ChevronDown size={14} />}
      </span>
    </button>
    {expanded && <div className="pl-[52px] pr-5 pb-3.5 max-w-[560px]">
      <ul aria-label={listAriaLabel} className="lindo-sort-list" style={{ height: `calc(${order.length} * var(--sort-row))` }}
        onPointerMove={e => {
          if (drag && drag.pointer === e.pointerId) setDrag({ ...drag, offset: offsetAt(e, drag) });
        }}
        onPointerUp={e => {
          if (!drag || drag.pointer !== e.pointerId) return;
          const to = Math.round(drag.from + offsetAt(e, drag) / drag.height);
          if (to !== drag.from) onChange(moveOrderItem(order, drag.from, to));
          setDrag(null);
        }}
        onPointerCancel={e => { if (drag?.pointer === e.pointerId) setDrag(null); }}
        onLostPointerCapture={e => { if (drag?.pointer === e.pointerId) setDrag(null); }}>
        {order.map((id, index) => {
          const Icon: OrderIconComponent = icons[id];
          const held = drag?.from === index;
          const position = held ? slot : preview.indexOf(id);
          const itemAttr = itemDataAttr === "nav"
            ? { "data-nav-item": id }
            : { "data-discover-order-item": id };
          return <li key={id} {...itemAttr} data-dragging={held}
            style={{ transform: `translateY(${position * 100}%)` }}>
            <button type="button" className="lindo-sort-row" aria-label={labels[id] + "，按上下方向键排序"}
              onPointerDown={e => {
                if (e.button !== 0 || e.isPrimary === false || drag) return;
                const height = e.currentTarget.parentElement!.getBoundingClientRect().height;
                if (!height) return;
                e.currentTarget.closest("ul")!.setPointerCapture(e.pointerId);
                setDrag({ from: index, pointer: e.pointerId, startY: e.clientY, height, offset: 0 });
              }}
              onKeyDown={e => {
                if (e.key === "Escape") { setDrag(null); return; }
                if (drag || (e.key !== "ArrowDown" && e.key !== "ArrowUp")) return;
                e.preventDefault();
                const to = index + (e.key === "ArrowDown" ? 1 : -1);
                if (to >= 0 && to < order.length) onChange(moveOrderItem(order, index, to));
              }}>
              <Icon size={16} /><span>{labels[id]}</span><span aria-hidden="true" className="lindo-sort-grip" />
            </button>
          </li>;
        })}
      </ul>
      {isCustomOrder && (
        <div className="mt-1.5 flex justify-end">
          <button
            type="button"
            onClick={() => {
              setDrag(null);
              onChange([...defaultOrder]);
            }}
            className="lindo-interactive rounded-md px-2 py-0.5 text-[12px] font-medium cursor-pointer"
            style={{ color: "var(--ink-tertiary)" }}
          >
            恢复默认顺序
          </button>
        </div>
      )}
    </div>}
    {!hideDivider && (
      <div className="ml-[52px] mr-5 h-[0.5px]" style={{ backgroundColor: "var(--hairline)" }} />
    )}
  </div>;
}

export function NavigationOrderSettings({ saved, hideDivider, onChange }: {
  saved?: string[];
  hideDivider?: boolean;
  onChange: (order: NavItem[]) => void;
}) {
  return (
    <SortableOrderSettings
      icon={<LinDoIcons.Layers size={19} />}
      title="主导航栏排序"
      listAriaLabel="拖动调整主导航栏排序"
      order={navigationOrder(saved)}
      defaultOrder={defaultNavOrder}
      labels={navLabels}
      icons={navIcons}
      itemDataAttr="nav"
      hideDivider={hideDivider}
      onChange={onChange}
    />
  );
}

export function DiscoverSectionOrderSettings({ saved, hideDivider, onChange }: {
  saved?: readonly string[];
  hideDivider?: boolean;
  onChange: (order: DiscoverSectionId[]) => void;
}) {
  return (
    <SortableOrderSettings
      icon={<LinDoIcons.Compass size={19} />}
      title="发现页板块排序"
      listAriaLabel="拖动调整发现页板块排序"
      order={discoverSectionOrder(saved)}
      defaultOrder={defaultDiscoverSectionOrder}
      labels={discoverSectionLabels}
      icons={discoverSectionIcons}
      itemDataAttr="discover"
      hideDivider={hideDivider}
      onChange={onChange}
    />
  );
}
