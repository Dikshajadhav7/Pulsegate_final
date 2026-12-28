import { Activity, Plus } from 'lucide-react';
import { useMemo } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { Button } from '@/components/common/Button';
import { Card } from '@/components/common/Card';
import { PageHeader } from '@/components/common/PageHeader';
import { SkeletonRows } from '@/components/common/SkeletonCard';
import { EmptyState, ErrorState } from '@/components/common/States';
import { StatusBadge } from '@/components/common/StatusBadge';
import { Table, Td, Th, Tr } from '@/components/common/Table';
import { EndpointForm } from '@/components/endpoints/EndpointForm';
import { useEndpoints, useWorkspaceSummary } from '@/hooks/queries';
import { formatFrequency, formatLatency, formatPercent, formatRelative } from '@/lib/format';
import { joinSummaries } from '@/lib/overview';
import { useWorkspaceId } from '@/lib/workspace';

export function Endpoints() {
  const workspaceId = useWorkspaceId();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const endpoints = useEndpoints(workspaceId);
  const summary = useWorkspaceSummary(workspaceId);
  const rows = useMemo(() => joinSummaries(endpoints.data ?? [], summary.data ?? []), [endpoints.data, summary.data]);

  const creating = params.get('new') === '1';
  const setCreating = (open: boolean) => setParams(open ? { new: '1' } : {}, { replace: true });

  return (
    <>
      <PageHeader
        title="Endpoints"
        description="Every monitored endpoint with its latest check and 24 hour uptime."
        actions={
          <Button onClick={() => setCreating(true)}>
            <Plus className="h-4 w-4" />
            Add endpoint
          </Button>
        }
      />
      <Card className="overflow-hidden">
        {endpoints.isError ? (
          <ErrorState error={endpoints.error} onRetry={() => void endpoints.refetch()} />
        ) : endpoints.isLoading ? (
          <SkeletonRows columns={6} />
        ) : rows.length === 0 ? (
          <EmptyState
            icon={Activity}
            title="No endpoints yet"
            description="Add the first endpoint to start collecting latency and uptime."
            action={<Button onClick={() => setCreating(true)}>Add endpoint</Button>}
          />
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Endpoint</Th>
                <Th>Status</Th>
                <Th align="right">Latency</Th>
                <Th align="right">Uptime 24h</Th>
                <Th>Schedule</Th>
                <Th>Last checked</Th>
              </tr>
            </thead>
            <tbody>
              {rows.map(({ endpoint, summary: stats }) => (
                <Tr key={endpoint.id} onClick={() => navigate(`/endpoints/${endpoint.id}`)}>
                  <Td>
                    <div className="font-medium text-fg">{endpoint.name}</div>
                    <div className="mt-0.5 max-w-md truncate font-mono text-xs text-fg-muted" title={endpoint.url}>
                      <span className="text-fg-secondary">{endpoint.method}</span> {endpoint.url}
                    </div>
                  </Td>
                  <Td>
                    <StatusBadge status={stats?.lastStatus} />
                  </Td>
                  <Td align="right" className="tabular font-mono text-fg">
                    {formatLatency(stats?.lastLatencyMs)}
                  </Td>
                  <Td align="right" className="tabular font-mono text-fg">
                    {formatPercent(stats?.uptimePercent)}
                  </Td>
                  <Td className="text-fg-secondary">{formatFrequency(endpoint.frequencyMinutes)}</Td>
                  <Td className="text-fg-secondary">{formatRelative(stats?.lastCheckedAt)}</Td>
                </Tr>
              ))}
            </tbody>
          </Table>
        )}
      </Card>
      <EndpointForm
        open={creating}
        workspaceId={workspaceId}
        onClose={() => setCreating(false)}
        onSaved={(endpointId) => navigate(`/endpoints/${endpointId}`)}
      />
    </>
  );
}
