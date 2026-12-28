import { useId } from 'react';
import { Area, AreaChart, ResponsiveContainer, Tooltip, YAxis } from 'recharts';
import { ChartTooltipBody } from '@/components/charts/ChartTooltip';
import { formatClock, formatLatency } from '@/lib/format';
import type { SparkPoint } from '@/types/api';

interface SparklineProps {
  points: SparkPoint[];
  color: string;
  height?: number;
}

/**
 * Hourly average latency for the last day. Hours without checks are left
 * as gaps rather than drawn as zero, which would read as "very fast".
 */
export function UptimeSparkline({ points, color, height = 40 }: SparklineProps) {
  const gradientId = `spark-${useId().replace(/:/g, '')}`;
  if (points.length < 2) {
    return <div style={{ height }} className="flex items-end"><div className="h-px w-full bg-line" /></div>;
  }
  return (
    <div style={{ height }}>
      <ResponsiveContainer width="100%" height="100%">
        <AreaChart data={points} margin={{ top: 2, right: 0, bottom: 0, left: 0 }}>
          <defs>
            <linearGradient id={gradientId} x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor={color} stopOpacity={0.25} />
              <stop offset="100%" stopColor={color} stopOpacity={0} />
            </linearGradient>
          </defs>
          <YAxis hide domain={[0, 'dataMax']} />
          <Tooltip
            cursor={false}
            isAnimationActive={false}
            content={({ active, payload }) => {
              const point = payload?.[0]?.payload as SparkPoint | undefined;
              if (!active || !point) return null;
              return <ChartTooltipBody title={formatClock(point.timestamp)} rows={[{ label: 'Avg latency', value: formatLatency(point.avgLatency), color }]} />;
            }}
          />
          <Area
            type="monotone"
            dataKey="avgLatency"
            stroke={color}
            strokeWidth={1.5}
            fill={`url(#${gradientId})`}
            connectNulls={false}
            isAnimationActive={false}
            dot={false}
            activeDot={{ r: 2.5, strokeWidth: 0, fill: color }}
          />
        </AreaChart>
      </ResponsiveContainer>
    </div>
  );
}
