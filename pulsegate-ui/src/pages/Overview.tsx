import { Activity, Plus } from 'lucide-react';
import { useMemo } from 'react';
import { Link } from 'react-router-dom';
import { Button } from '@/components/common/Button';
import { Card } from '@/components/common/Card';
import { EndpointStatusCard } from '@/components/common/EndpointStatusCard';
import { PageHeader } from '@/components/common/PageHeader';
import { SkeletonCard } from '@/components/common/SkeletonCard';
import { StatCard } from '@/components/common/StatCard';
import { EmptyState, ErrorState } from '@/components/common/States';
import { useEndpoints, useIncidents, useWorkspaceSummary } from '@/hooks/queries';
import { formatLatency } from '@/lib/format';
import { computeStats, joinSummaries, sortByAttention } from '@/lib/overview';
import { useWorkspaceId } from '@/lib/workspace';

function uptimeTone(uptime: number | null): 'healthy' | 'degraded' | 'down' | 'default' {
  if (uptime === null) return 'default';
  if (uptime >= 99.9) return 'healthy';
  if (uptime >= 99) return 'degraded';
  return 'down';
}

export function Overview() {
  const workspaceId = useWorkspaceId();
  const endpoints = useEndpoints(workspaceId);
  const summary = useWorkspaceSummary(workspaceId);
  const openIncidents = useIncidents(workspaceId, 'OPEN');

  const rows = useMemo(
    () => sortByAttention(joinSummaries(endpoints.data ?? [], summary.data ?? [])),
    [endpoints.data, summary.data],
  );
  const stats = useMemo(() => computeStats(rows), [rows]);
  const loading = endpoints.isLoading || summary.isLoading;
  const alerted = openIncidents.data?.filter((incident) => incident.suppressedByIncidentId === null).length;
  const suppressed = (openIncidents.data?.length ?? 0) - (alerted ?? 0);

  return (
    <>
      <PageHeader
        title="Overview"
        description="Health of every endpoint in this workspace over the last 24 hours."
        actions={
          <Link to="/endpoints?new=1">
            <Button>
              <Plus className="h-4 w-4" />
              Add endpoint
            </Button>
          </Link>
        }
      />

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard
          label="Global uptime"
          value={stats.uptimePercent}
          format={(value) => `${value.toFixed(2)}%`}
          tone={uptimeTone(stats.uptimePercent)}
          loading={loading}
          footnote="Weighted by checks, last 24h"
        />
        <StatCard
          label="Active incidents"
          value={alerted}
          format={(value) => Math.round(value).toString()}
          tone={alerted ? 'down' : 'healthy'}
          loading={openIncidents.isLoading}
          footnote={suppressed > 0 ? `${suppressed} more suppressed by upstream failures` : 'Alerted incidents still open'}
        />
        <StatCard
          label="Average latency"
          value={stats.avgLatency}
          format={(value) => formatLatency(value)}
          loading={loading}
          footnote="Mean response time, last 24h"
        />
        <StatCard
          label="Endpoints healthy"
          value={stats.total === 0 ? null : stats.counts.UP}
          format={(value) => `${Math.round(value)} / ${stats.total}`}
          tone={stats.counts.DOWN > 0 ? 'down' : stats.counts.DEGRADED > 0 ? 'degraded' : 'healthy'}
          loading={loading}
          footnote={
            stats.total === 0
              ? 'No endpoints yet'
              : `${stats.counts.DEGRADED} degraded, ${stats.counts.DOWN} down, ${stats.counts.PENDING} pending`
          }
        />
      </div>

      <h2 className="mb-3 mt-8 text-sm">Endpoints</h2>
      {endpoints.isError || summary.isError ? (
        <Card>
          <ErrorState error={endpoints.error ?? summary.error} onRetry={() => void Promise.all([endpoints.refetch(), summary.refetch()])} />
        </Card>
      ) : loading ? (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 6 }, (_, index) => (
            <SkeletonCard key={index} lines={4} />
          ))}
        </div>
      ) : rows.length === 0 ? (
        <Card>
          <EmptyState
            icon={Activity}
            title="No endpoints yet"
            description="Add an endpoint and PulseGate will start checking it on the schedule you choose."
            action={
              <Link to="/endpoints?new=1">
                <Button>Add endpoint</Button>
              </Link>
            }
          />
        </Card>
      ) : (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-3">
          {rows.map((row) => (
            <EndpointStatusCard key={row.endpoint.id} row={row} />
          ))}
        </div>
      )}
    </>
  );
}
