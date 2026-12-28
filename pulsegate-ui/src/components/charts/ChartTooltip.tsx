import type { ReactNode } from 'react';

export interface TooltipRow {
  label: string;
  value: string;
  color?: string;
}

/** Shared tooltip body so every chart's hover state looks the same. */
export function ChartTooltipBody({ title, rows }: { title: ReactNode; rows: TooltipRow[] }) {
  return (
    <div className="animate-tooltip-in rounded-tooltip bg-panel px-3 py-2 text-xs text-fg shadow-none">
      <div className="mb-1 text-fg-muted">{title}</div>
      {rows.map((row) => (
        <div key={row.label} className="flex items-center justify-between gap-6">
          <span className="flex items-center gap-1.5 text-fg-secondary">
            {row.color && <span className="h-1.5 w-1.5 rounded-full" style={{ backgroundColor: row.color }} />}
            {row.label}
          </span>
          <span className="tabular font-mono text-fg">{row.value}</span>
        </div>
      ))}
    </div>
  );
}

/** Axis and grid styling shared by recharts charts: muted ticks, gridlines at 10% opacity, no axis lines. */
export const chartTheme = {
  grid: { stroke: '#fafafa', strokeOpacity: 0.1, strokeDasharray: '0', vertical: false },
  axisTick: { fill: '#71717a', fontSize: 11, fontFamily: 'JetBrains Mono, monospace' },
  cursor: { stroke: '#52525b', strokeWidth: 1 },
} as const;
