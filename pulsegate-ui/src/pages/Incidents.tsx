import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import clsx from 'clsx';
import { CheckCircle2, ShieldCheck } from 'lucide-react';
import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { incidentsApi } from '@/api/alerts';
import { Button } from '@/components/common/Button';
import { Card } from '@/components/common/Card';
import { Dialog } from '@/components/common/Dialog';
import { PageHeader } from '@/components/common/PageHeader';
import { SeverityBadge, useEndpointNames } from '@/components/common/SeverityBadge';
import { Skeleton, SkeletonRows } from '@/components/common/SkeletonCard';
import { EmptyState, ErrorState } from '@/components/common/States';
import { Badge } from '@/components/common/StatusBadge';
import { Table, Td, Th, Tr } from '@/components/common/Table';
import { useEndpoints, useIncidents } from '@/hooks/queries';
import { formatDateTime, formatDuration } from '@/lib/format';
import { useWorkspaceId } from '@/lib/workspace';
import type { Incident, IncidentStatus, TimelineType } from '@/types/api';

const FILTERS: { value: IncidentStatus | undefined; label: string }[] = [
  { value: 'OPEN', label: 'Active' },
  { value: 'RESOLVED', label: 'Resolved' },
  { value: undefined, label: 'All' },
];

const timelineDot: Record<TimelineType, string> = {
  OPENED: 'bg-down',
  SUPPRESSED: 'bg-fg-muted',
  UNSUPPRESSED: 'bg-degraded',
  NOTIFIED: 'bg-interactive',
  NOTIFICATION_FAILED: 'bg-degraded',
  RESOLVED: 'bg-healthy',
};

const timelineLabel: Record<TimelineType, string> = {
  OPENED: 'Opened',
  SUPPRESSED: 'Suppressed',
  UNSUPPRESSED: 'Suppression lifted',
  NOTIFIED: 'Notified',
  NOTIFICATION_FAILED: 'Notification failed',
  RESOLVED: 'Resolved',
};

function IncidentStatusBadge({ incident }: { incident: Incident }) {
  if (incident.status === 'RESOLVED') return <Badge tone="healthy">Resolved</Badge>;
  if (incident.suppressedByIncidentId !== null) return <Badge tone="neutral">Suppressed</Badge>;
  return <Badge tone="down" pulse>Open</Badge>;
}

function IncidentDialog({ incidentId, endpointName, onClose, onOpenIncident }: {
  incidentId: number | null;
  endpointName: (endpointId: number) => string;
  onClose: () => void;
  onOpenIncident: (incidentId: number) => void;
}) {
  const queryClient = useQueryClient();
  const detail = useQuery({
    queryKey: ['incident', incidentId],
    queryFn: () => incidentsApi.get(incidentId ?? 0),
    enabled: incidentId !== null,
  });
  const resolve = useMutation({
    mutationFn: () => incidentsApi.resolve(incidentId ?? 0),
    onSuccess: () => Promise.all([
      queryClient.invalidateQueries({ queryKey: ['incidents'] }),
      queryClient.invalidateQueries({ queryKey: ['incident', incidentId] }),
    ]),
  });
  const incident = detail.data?.incident;

  return (
    <Dialog
      open={incidentId !== null}
      onClose={onClose}
      width="lg"
      title={incident ? `Incident #${incident.id}` : 'Incident'}
      description={incident ? `${incident.condition} on ${endpointName(incident.endpointId)}` : undefined}
      footer={
        incident?.status === 'OPEN' ? (
          <Button onClick={() => resolve.mutate()} disabled={resolve.isPending}>
            <CheckCircle2 className="h-4 w-4" /> {resolve.isPending ? 'Resolving' : 'Mark resolved'}
          </Button>
        ) : undefined
      }
    >
      {detail.isLoading || !incident ? (
        <div className="space-y-3"><Skeleton className="h-4 w-1/2" /><Skeleton className="h-4 w-2/3" /><Skeleton className="h-24" /></div>
      ) : (
        <>
          <div className="flex flex-wrap items-center gap-2">
            <SeverityBadge severity={incident.severity} />
            <IncidentStatusBadge incident={incident} />
          </div>
          {incident.description && <p className="mt-3 text-sm text-fg">{incident.description}</p>}
          <dl className="mt-4 grid grid-cols-3 gap-4 text-xs">
            <div><dt className="text-fg-muted">Started</dt><dd className="mt-0.5 text-fg">{formatDateTime(incident.startedAt)}</dd></div>
            <div><dt className="text-fg-muted">Duration</dt><dd className="tabular mt-0.5 font-mono text-fg">{formatDuration(incident.startedAt, incident.resolvedAt)}</dd></div>
            <div><dt className="text-fg-muted">Rule</dt><dd className="mt-0.5"><Link to={`/alerts?rule=${incident.ruleId}`} className="text-interactive hover:underline">#{incident.ruleId} {incident.condition}</Link></dd></div>
          </dl>
          {incident.suppressedByIncidentId !== null && (
            <p className="mt-4 rounded-md border border-line bg-base px-3 py-2 text-xs">
              Held back because an upstream endpoint is failing. Root cause:{' '}
              <button type="button" className="text-interactive hover:underline" onClick={() => onOpenIncident(incident.suppressedByIncidentId ?? 0)}>
                incident #{incident.suppressedByIncidentId}
              </button>
            </p>
          )}
          <h3 className="mb-3 mt-6 text-xs font-medium text-fg-secondary">Timeline</h3>
          <ol className="relative ml-1.5 border-l border-line">
            {detail.data?.timeline.map((entry, index) => (
              <li key={`${entry.occurredAt}-${index}`} className="mb-4 ml-4 last:mb-0">
                <span className={clsx('absolute -left-[4.5px] mt-1.5 h-2 w-2 rounded-full', timelineDot[entry.type])} />
                <div className="flex items-baseline justify-between gap-4">
                  <span className="text-xs font-medium text-fg">{timelineLabel[entry.type]}</span>
                  <span className="text-xs text-fg-muted">{formatDateTime(entry.occurredAt)}</span>
                </div>
                {entry.detail && <p className="mt-0.5 text-xs text-fg-muted">{entry.detail}</p>}
              </li>
            ))}
          </ol>
        </>
      )}
    </Dialog>
  );
}

export function Incidents() {
  const workspaceId = useWorkspaceId();
  const [params, setParams] = useSearchParams();
  const [filter, setFilter] = useState<IncidentStatus | undefined>('OPEN');
  const incidents = useIncidents(workspaceId, filter);
  const endpointName = useEndpointNames(useEndpoints(workspaceId).data);
  const selected = params.get('incident');

  const open = (incidentId: number | null) => setParams(incidentId === null ? {} : { incident: String(incidentId) }, { replace: true });

  return (
    <>
      <PageHeader title="Incidents" description="Opened by alert rules; dependents of a failing upstream are recorded but held back." />
      <div className="mb-4 inline-flex rounded-md border border-line p-0.5" role="tablist">
        {FILTERS.map((option) => (
          <button key={option.label} type="button" role="tab" aria-selected={filter === option.value} onClick={() => setFilter(option.value)}
            className={clsx('h-7 rounded px-3 text-xs font-medium transition-colors duration-hover', filter === option.value ? 'bg-panel text-fg' : 'text-fg-muted hover:text-fg')}>
            {option.label}
          </button>
        ))}
      </div>
      <Card className="overflow-hidden">
        {incidents.isError ? (
          <ErrorState error={incidents.error} onRetry={() => void incidents.refetch()} />
        ) : incidents.isLoading ? (
          <SkeletonRows columns={6} />
        ) : (incidents.data?.length ?? 0) === 0 ? (
          <EmptyState icon={ShieldCheck} title={filter === 'OPEN' ? 'No active incidents' : 'No incidents'} description="Incidents appear here when an alert rule fires." />
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Severity</Th>
                <Th>Incident</Th>
                <Th>Endpoint</Th>
                <Th>Status</Th>
                <Th>Started</Th>
                <Th align="right">Duration</Th>
              </tr>
            </thead>
            <tbody>
              {incidents.data?.map((incident) => (
                <Tr key={incident.id} onClick={() => open(incident.id)}>
                  <Td><SeverityBadge severity={incident.severity} /></Td>
                  <Td>
                    <div className="font-mono text-xs text-fg">{incident.condition}</div>
                    <div className="mt-0.5 max-w-sm truncate text-xs text-fg-muted">{incident.description}</div>
                  </Td>
                  <Td className="text-fg">{endpointName(incident.endpointId)}</Td>
                  <Td><IncidentStatusBadge incident={incident} /></Td>
                  <Td className="text-fg-secondary">{formatDateTime(incident.startedAt)}</Td>
                  <Td align="right" className="tabular font-mono text-fg-secondary">{formatDuration(incident.startedAt, incident.resolvedAt)}</Td>
                </Tr>
              ))}
            </tbody>
          </Table>
        )}
      </Card>
      <IncidentDialog incidentId={selected ? Number(selected) : null} endpointName={endpointName} onClose={() => open(null)} onOpenIncident={open} />
    </>
  );
}
