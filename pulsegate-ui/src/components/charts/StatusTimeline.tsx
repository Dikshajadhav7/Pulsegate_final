import clsx from 'clsx';
import { useState } from 'react';
import { ChartTooltipBody } from '@/components/charts/ChartTooltip';
import { formatDateTime, formatLatency } from '@/lib/format';
import type { SeriesPoint } from '@/types/api';

export type BucketHealth = 'healthy' | 'partial' | 'down' | 'empty';

/** A bucket is down only when every check in it failed; some failures is a partial outage. */
export function bucketHealth(point: SeriesPoint): BucketHealth {
  if (point.checks === 0) return 'empty';
  if (point.failures === 0) return 'healthy';
  return point.failures === point.checks ? 'down' : 'partial';
}

const colours: Record<BucketHealth, string> = {
  healthy: 'bg-healthy',
  partial: 'bg-degraded',
  down: 'bg-down',
  empty: 'bg-panel',
};

/** One bar per time bucket, Statuspage style, so outages read at a glance across the whole window. */
export function StatusTimeline({ points }: { points: SeriesPoint[] }) {
  const [hovered, setHovered] = useState<number | null>(null);
  const active = hovered === null ? undefined : points[hovered];

  return (
    <div className="relative">
      <div className="flex h-8 items-stretch gap-px" onMouseLeave={() => setHovered(null)}>
        {points.map((point, index) => (
          <div
            key={point.timestamp}
            onMouseEnter={() => setHovered(index)}
            className={clsx(
              'flex-1 rounded-[1px] transition-opacity duration-status',
              colours[bucketHealth(point)],
              hovered !== null && hovered !== index && 'opacity-50',
            )}
          />
        ))}
      </div>
      {active && hovered !== null && (
        <div
          className="pointer-events-none absolute top-10 z-10 -translate-x-1/2"
          style={{ left: `${((hovered + 0.5) / points.length) * 100}%` }}
        >
          <ChartTooltipBody
            title={formatDateTime(active.timestamp)}
            rows={[
              { label: 'Checks', value: String(active.checks) },
              { label: 'Failures', value: String(active.failures) },
              { label: 'Avg latency', value: formatLatency(active.avgLatency) },
            ]}
          />
        </div>
      )}
    </div>
  );
}
