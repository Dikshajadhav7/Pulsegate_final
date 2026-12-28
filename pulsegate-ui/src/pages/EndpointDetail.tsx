import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import clsx from 'clsx';
import { ArrowLeft, Gauge, Link2, Pencil, Play, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { analyticsApi, slaApi } from '@/api/analytics';
import { ApiError } from '@/api/client';
import { endpointsApi } from '@/api/endpoints';
import { BurnRateGauge } from '@/components/charts/BurnRateGauge';
import { LatencyChart, LatencyLegend } from '@/components/charts/LatencyChart';
import { StatusTimeline } from '@/components/charts/StatusTimeline';
import { Button } from '@/components/common/Button';
import { Card, CardHeader } from '@/components/common/Card';
import { Dialog } from '@/components/common/Dialog';
import { Skeleton, SkeletonCard } from '@/components/common/SkeletonCard';
import { StatCard } from '@/components/common/StatCard';
import { EmptyState, ErrorState } from '@/components/common/States';
import { Badge, StatusBadge } from '@/components/common/StatusBadge';
import { EndpointForm } from '@/components/endpoints/EndpointForm';
import { LIVE_REFRESH_MS, useWorkspaceSummary } from '@/hooks/queries';
import { formatDateTime, formatFrequency, formatLatency, formatPercent, formatRelative } from '@/lib/format';
import { useWorkspaceId } from '@/lib/workspace';
import type { ChainResult, SlaPolicy } from '@/types/api';

const PERIODS = ['1h', '24h', '7d'] as const;
type Period = (typeof PERIODS)[number];

function PeriodPicker({ value, onChange }: { value: Period; onChange: (period: Period) => void }) {
  return (
    <div role="radiogroup" aria-label="Time range" className="inline-flex rounded-md border border-line p-0.5">
      {PERIODS.map((period) => (
        <button
          key={period}
          type="button"
          role="radio"
          aria-checked={value === period}
          onClick={() => onChange(period)}
          className={clsx(
            'h-6 rounded px-2.5 font-mono text-xs transition-colors duration-hover',
            value === period ? 'bg-panel text-fg' : 'text-fg-muted hover:text-fg',
          )}
        >
          {period}
        </button>
      ))}
    </div>
  );
}

function ChainRun({ run }: { run: ChainResult }) {
  return (
    <div className="px-5 py-3 odd:bg-elevated even:bg-base">
      <div className="flex items-center justify-between">
        <StatusBadge status={run.overallStatus} />
        <span className="text-xs text-fg-muted">{formatDateTime(run.timestamp)}</span>
      </div>
      <ol className="mt-2.5 space-y-1">
        {run.steps.map((step) => {
          const ok = step.status !== null && step.status < 400;
          return (
            <li key={step.stepOrder} className="flex items-center gap-3 font-mono text-xs">
              <span className="w-5 text-fg-muted">{step.stepOrder}</span>
              <span className={clsx('w-10', step.status === null ? 'text-fg-muted' : ok ? 'text-healthy' : 'text-down')}>
                {step.status ?? '---'}
              </span>
              <span className="w-16 text-right text-fg-secondary">{formatLatency(step.latencyMs)}</span>
              <span className="min-w-0 flex-1 truncate text-fg-muted" title={step.url}>
                {step.url}
              </span>
            </li>
          );
        })}
      </ol>
    </div>
  );
}

function PolicyBurn({ policy }: { policy: SlaPolicy }) {
  const burn = useQuery({
    queryKey: ['sla', 'burnrate', policy.policyId],
    queryFn: () => slaApi.burnRate(policy.policyId),
    refetchInterval: LIVE_REFRESH_MS,
  });
  const objective = 100 - policy.errorBudgetPercent;
  return (
    <div className="px-5 py-4">
      <div className="mb-3 flex items-center justify-between text-xs">
        <span className="font-mono text-fg">{objective}% over {policy.periodHours}h</span>
        {burn.data && (burn.data.thresholdExceeded ? <Badge tone="down">Burning</Badge> : <Badge tone="healthy">Within budget</Badge>)}
      </div>
      {burn.isLoading ? (
        <Skeleton className="mx-auto h-24 w-48" />
      ) : burn.data ? (
        <>
          <BurnRateGauge burnRate={burn.data.currentBurnRate} threshold={burn.data.threshold} exceeded={burn.data.thresholdExceeded} />
          <div className="mt-3 text-center text-xs text-fg-muted">
            Budget remaining{' '}
            <span className={clsx('tabular font-mono', (burn.data.remainingBudget ?? 0) < 0 ? 'text-down' : 'text-fg')}>
              {formatPercent(burn.data.remainingBudget, 1)}
            </span>
          </div>
        </>
      ) : (
        <p className="text-xs text-fg-muted">Burn rate unavailable.</p>
      )}
    </div>
  );
}

export function EndpointDetail() {
  const endpointId = Number(useParams().endpointId);
  const workspaceId = useWorkspaceId();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [period, setPeriod] = useState<Period>('24h');
  const [editing, setEditing] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);

  const endpoint = useQuery({ queryKey: ['endpoint', endpointId], queryFn: () => endpointsApi.get(endpointId) });
  const summary = useWorkspaceSummary(workspaceId);
  const trends = useQuery({
    queryKey: ['analytics', 'trends', endpointId, period],
    queryFn: () => analyticsApi.trends(endpointId, period),
    refetchInterval: LIVE_REFRESH_MS,
  });
  const series = useQuery({
    queryKey: ['analytics', 'series', endpointId, period],
    queryFn: () => analyticsApi.series(endpointId, period),
    refetchInterval: LIVE_REFRESH_MS,
  });
  const chains = useQuery({
    queryKey: ['analytics', 'chains', endpointId],
    queryFn: () => analyticsApi.chains(endpointId, 5),
    refetchInterval: LIVE_REFRESH_MS,
  });
  const policies = useQuery({ queryKey: ['sla', 'policies', workspaceId], queryFn: () => slaApi.policies(workspaceId) });

  const probe = useMutation({
    mutationFn: () => endpointsApi.probe(endpointId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['analytics'] }),
  });
  const remove = useMutation({
    mutationFn: () => endpointsApi.remove(endpointId),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['endpoints', workspaceId] });
      navigate('/endpoints', { replace: true });
    },
  });

  if (endpoint.isError) {
    const notFound = endpoint.error instanceof ApiError && endpoint.error.status === 404;
    return (
      <Card>
        {notFound ? (
          <EmptyState icon={Link2} title="Endpoint not found" description="It may have been deleted or belong to another workspace."
            action={<Link to="/endpoints"><Button variant="secondary">All endpoints</Button></Link>} />
        ) : (
          <ErrorState error={endpoint.error} onRetry={() => void endpoint.refetch()} />
        )}
      </Card>
    );
  }

  const current = summary.data?.find((row) => row.endpointId === endpointId);
  const endpointPolicies = policies.data?.filter((policy) => policy.endpointId === endpointId) ?? [];
  const stats = trends.data;

  return (
    <>
      <Link to="/endpoints" className="mb-4 inline-flex items-center gap-1.5 text-xs text-fg-muted transition-colors duration-hover hover:text-fg">
        <ArrowLeft className="h-3.5 w-3.5" /> Endpoints
      </Link>

      <div className="mb-6 flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          {endpoint.data ? (
            <>
              <div className="flex items-center gap-3">
                <h1 className="truncate text-xl tracking-tight">{endpoint.data.name}</h1>
                <StatusBadge status={current?.lastStatus} />
              </div>
              <p className="mt-1 truncate font-mono text-xs text-fg-muted">
                <span className="text-fg-secondary">{endpoint.data.method}</span> {endpoint.data.url}
              </p>
              <p className="mt-1 text-xs text-fg-muted">
                Checked {formatFrequency(endpoint.data.frequencyMinutes)}, expects HTTP {endpoint.data.expectedStatus}
                {current?.lastCheckedAt && <> &middot; last check {formatRelative(current.lastCheckedAt)}</>}
              </p>
            </>
          ) : (
            <>
              <Skeleton className="h-6 w-56" />
              <Skeleton className="mt-2 h-3 w-80" />
            </>
          )}
        </div>
        <div className="flex items-center gap-2">
          <Button variant="secondary" onClick={() => probe.mutate()} disabled={probe.isPending}>
            <Play className="h-3.5 w-3.5" />
            {probe.isPending ? 'Checking' : 'Run check'}
          </Button>
          <Button variant="secondary" onClick={() => setEditing(true)} disabled={!endpoint.data}>
            <Pencil className="h-3.5 w-3.5" /> Edit
          </Button>
          <Button variant="danger" onClick={() => setConfirmingDelete(true)} aria-label="Delete endpoint">
            <Trash2 className="h-3.5 w-3.5" />
          </Button>
        </div>
      </div>

      {probe.data && (
        <div role="status" className="mb-6 flex items-center gap-3 rounded-card border border-line bg-elevated px-4 py-2.5 text-xs animate-fade-in">
          <StatusBadge status={probe.data.status} />
          <span className="font-mono text-fg">{probe.data.httpCode ?? 'no response'}</span>
          <span className="font-mono text-fg-secondary">{formatLatency(probe.data.latencyMs)}</span>
          {probe.data.failureReason && <span className="text-fg-muted">{probe.data.failureReason}</span>}
        </div>
      )}

      <div className="grid grid-cols-2 gap-4 xl:grid-cols-4">
        <StatCard label={`Uptime ${period}`} value={stats?.uptimePercent} format={(value) => `${value.toFixed(2)}%`} loading={trends.isLoading}
          footnote={stats ? `${stats.totalChecks} checks` : undefined} />
        <StatCard label="p50 latency" value={stats?.p50} format={formatLatency} loading={trends.isLoading} />
        <StatCard label="p95 latency" value={stats?.p95} format={formatLatency} loading={trends.isLoading} />
        <StatCard label="p99 latency" value={stats?.p99} format={formatLatency} loading={trends.isLoading} />
      </div>

      <div className="mt-6 grid grid-cols-1 gap-6 xl:grid-cols-3">
        <div className="space-y-6 xl:col-span-2">
          <Card>
            <CardHeader title="Response time" description="Average and 95th percentile per interval" action={<div className="flex items-center gap-4"><LatencyLegend /><PeriodPicker value={period} onChange={setPeriod} /></div>} />
            <div className="px-3 py-4">
              {series.isLoading ? (
                <Skeleton className="mx-2 h-[260px]" />
              ) : series.isError ? (
                <ErrorState error={series.error} onRetry={() => void series.refetch()} />
              ) : (series.data?.length ?? 0) === 0 ? (
                <EmptyState icon={Gauge} title="No checks in this range" description="Results appear here once the endpoint has been probed." />
              ) : (
                <LatencyChart points={series.data ?? []} multiDay={period === '7d'} />
              )}
            </div>
          </Card>
          <Card>
            <CardHeader title="Status history" description={`Each bar is one interval over the last ${period}`} />
            <div className="px-5 py-5">
              {series.isLoading ? <Skeleton className="h-8" /> : <StatusTimeline points={series.data ?? []} />}
              <div className="mt-3 flex gap-4 text-xs text-fg-muted">
                <span className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-sm bg-healthy" /> All checks passed</span>
                <span className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-sm bg-degraded" /> Some failed</span>
                <span className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-sm bg-down" /> All failed</span>
              </div>
            </div>
          </Card>
        </div>

        <div className="space-y-6">
          <Card>
            <CardHeader title="SLA burn rate" description="Long-window burn against the policy's alert threshold" />
            {policies.isLoading ? (
              <div className="p-5"><Skeleton className="mx-auto h-24 w-48" /></div>
            ) : endpointPolicies.length === 0 ? (
              <EmptyState icon={Gauge} title="No SLA policy" description="Define an error budget to track how fast it is spent."
                action={<Link to="/sla"><Button variant="secondary" size="sm">Add policy</Button></Link>} />
            ) : (
              <div className="divide-y divide-line">
                {endpointPolicies.map((policy) => <PolicyBurn key={policy.policyId} policy={policy} />)}
              </div>
            )}
          </Card>
          <Card className="overflow-hidden">
            <CardHeader title="Chain probes" description="Latest multi-step runs" />
            {chains.isLoading ? (
              <SkeletonCard className="border-0" />
            ) : (chains.data?.length ?? 0) === 0 ? (
              <EmptyState icon={Link2} title="No chain runs" description="Configure chain steps through the API to probe dependent calls in sequence." />
            ) : (
              chains.data?.map((run) => <ChainRun key={run.timestamp} run={run} />)
            )}
          </Card>
        </div>
      </div>

      {endpoint.data && (
        <EndpointForm open={editing} workspaceId={workspaceId} endpoint={endpoint.data} onClose={() => setEditing(false)} />
      )}
      <Dialog
        open={confirmingDelete}
        onClose={() => setConfirmingDelete(false)}
        title="Delete endpoint"
        description="Checks stop immediately. Stored results and incidents are kept."
        footer={
          <>
            <Button variant="secondary" onClick={() => setConfirmingDelete(false)}>Cancel</Button>
            <Button variant="danger" onClick={() => remove.mutate()} disabled={remove.isPending}>
              {remove.isPending ? 'Deleting' : 'Delete endpoint'}
            </Button>
          </>
        }
      >
        <p className="text-sm">
          Delete <span className="font-medium text-fg">{endpoint.data?.name}</span>? This cannot be undone.
        </p>
      </Dialog>
    </>
  );
}
