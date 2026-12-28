import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { ChartTooltipBody, chartTheme } from '@/components/charts/ChartTooltip';
import { formatClock, formatDateTime, formatLatency } from '@/lib/format';
import type { SeriesPoint } from '@/types/api';

const AVG_COLOR = '#3b82f6';
const P95_COLOR = '#8b5cf6';

export function LatencyChart({ points, height = 260, multiDay = false }: { points: SeriesPoint[]; height?: number; multiDay?: boolean }) {
  return (
    <div style={{ height }}>
      <ResponsiveContainer width="100%" height="100%">
        <LineChart data={points} margin={{ top: 8, right: 8, bottom: 0, left: 0 }}>
          <CartesianGrid {...chartTheme.grid} />
          <XAxis
            dataKey="timestamp"
            tickFormatter={(value: string) => (multiDay ? formatDateTime(value) : formatClock(value))}
            tick={chartTheme.axisTick}
            axisLine={false}
            tickLine={false}
            minTickGap={48}
          />
          <YAxis
            tickFormatter={(value: number) => formatLatency(value)}
            tick={chartTheme.axisTick}
            axisLine={false}
            tickLine={false}
            width={56}
          />
          <Tooltip
            cursor={chartTheme.cursor}
            isAnimationActive={false}
            content={({ active, payload }) => {
              const point = payload?.[0]?.payload as SeriesPoint | undefined;
              if (!active || !point) return null;
              return (
                <ChartTooltipBody
                  title={formatDateTime(point.timestamp)}
                  rows={[
                    { label: 'Average', value: formatLatency(point.avgLatency), color: AVG_COLOR },
                    { label: 'p95', value: formatLatency(point.p95), color: P95_COLOR },
                    { label: 'Checks', value: `${point.checks - point.failures}/${point.checks} ok` },
                  ]}
                />
              );
            }}
          />
          <Line type="monotone" dataKey="avgLatency" name="Average" stroke={AVG_COLOR} strokeWidth={1.75} dot={false} connectNulls={false} animationDuration={400} />
          <Line type="monotone" dataKey="p95" name="p95" stroke={P95_COLOR} strokeWidth={1.5} strokeDasharray="4 3" dot={false} connectNulls={false} animationDuration={400} />
        </LineChart>
      </ResponsiveContainer>
    </div>
  );
}

export function LatencyLegend() {
  return (
    <div className="flex items-center gap-4 text-xs text-fg-muted">
      <span className="flex items-center gap-1.5">
        <span className="h-0.5 w-3 rounded" style={{ backgroundColor: AVG_COLOR }} /> Average
      </span>
      <span className="flex items-center gap-1.5">
        <span className="h-0.5 w-3 rounded" style={{ backgroundColor: P95_COLOR }} /> p95
      </span>
    </div>
  );
}
