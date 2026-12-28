import { Link } from 'react-router-dom';
import { UptimeSparkline } from '@/components/charts/UptimeSparkline';
import { Card } from '@/components/common/Card';
import { StatusBadge, statusColor } from '@/components/common/StatusBadge';
import { formatLatency, formatPercent, formatRelative } from '@/lib/format';
import type { EndpointRow } from '@/lib/overview';

export function EndpointStatusCard({ row }: { row: EndpointRow }) {
  const { endpoint, summary } = row;
  const color = statusColor(summary?.lastStatus);
  return (
    <Link to={`/endpoints/${endpoint.id}`} className="block rounded-card">
      <Card interactive className="flex h-full flex-col p-4">
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <div className="truncate text-sm font-medium text-fg">{endpoint.name}</div>
            <div className="mt-0.5 truncate font-mono text-xs text-fg-muted" title={endpoint.url}>
              <span className="text-fg-secondary">{endpoint.method}</span> {endpoint.url.replace(/^https?:\/\//, '')}
            </div>
          </div>
          <StatusBadge status={summary?.lastStatus} />
        </div>
        <div className="mt-4">
          <UptimeSparkline points={summary?.sparkline ?? []} color={color} />
        </div>
        <dl className="mt-3 grid grid-cols-3 gap-2 text-xs">
          <div>
            <dt className="text-fg-muted">Latency</dt>
            <dd className="tabular mt-0.5 font-mono text-fg">{formatLatency(summary?.lastLatencyMs)}</dd>
          </div>
          <div>
            <dt className="text-fg-muted">Uptime 24h</dt>
            <dd className="tabular mt-0.5 font-mono text-fg">{formatPercent(summary?.uptimePercent)}</dd>
          </div>
          <div>
            <dt className="text-fg-muted">Checked</dt>
            <dd className="mt-0.5 text-fg-secondary">{formatRelative(summary?.lastCheckedAt)}</dd>
          </div>
        </dl>
      </Card>
    </Link>
  );
}
