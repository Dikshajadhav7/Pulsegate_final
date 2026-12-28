import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Gauge, Plus, Trash2 } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { slaApi } from '@/api/analytics';
import { ApiError } from '@/api/client';
import { Button } from '@/components/common/Button';
import { Card } from '@/components/common/Card';
import { Dialog } from '@/components/common/Dialog';
import { Field, Input, Select } from '@/components/common/Field';
import { PageHeader } from '@/components/common/PageHeader';
import { useEndpointNames } from '@/components/common/SeverityBadge';
import { Skeleton, SkeletonRows } from '@/components/common/SkeletonCard';
import { EmptyState, ErrorState } from '@/components/common/States';
import { Badge } from '@/components/common/StatusBadge';
import { Table, Td, Th, Tr } from '@/components/common/Table';
import { LIVE_REFRESH_MS, useEndpoints } from '@/hooks/queries';
import { formatPercent } from '@/lib/format';
import { useWorkspaceId } from '@/lib/workspace';
import type { SlaPolicy } from '@/types/api';

const PERIODS = [
  { hours: 24, label: '1 day' },
  { hours: 168, label: '7 days' },
  { hours: 720, label: '30 days' },
  { hours: 2160, label: '90 days' },
];

/** Bar scaled so the threshold sits at the right edge's three-quarter mark, matching the gauge. */
function BurnBar({ burnRate, threshold, exceeded }: { burnRate: number | null; threshold: number; exceeded: boolean }) {
  const fraction = burnRate === null ? 0 : Math.min(1, burnRate / (threshold / 0.75));
  const colour = exceeded ? 'bg-down' : burnRate !== null && burnRate >= 1 ? 'bg-degraded' : 'bg-healthy';
  return (
    <div className="flex items-center gap-3">
      <div className="relative h-1.5 w-40 overflow-hidden rounded-full bg-panel">
        <div className={`h-full rounded-full transition-all duration-status ${colour}`} style={{ width: `${fraction * 100}%` }} />
        <div className="absolute inset-y-0 left-3/4 w-px bg-fg/60" />
      </div>
      <span className="tabular w-14 font-mono text-xs text-fg">{burnRate === null ? '--' : `${burnRate.toFixed(1)}x`}</span>
    </div>
  );
}

function PolicyRow({ policy, endpointName, onDelete }: { policy: SlaPolicy; endpointName: string; onDelete: () => void }) {
  const burn = useQuery({
    queryKey: ['sla', 'burnrate', policy.policyId],
    queryFn: () => slaApi.burnRate(policy.policyId),
    refetchInterval: LIVE_REFRESH_MS,
  });
  const remaining = burn.data?.remainingBudget ?? null;
  return (
    <Tr>
      <Td>
        <Link to={`/endpoints/${policy.endpointId}`} className="font-medium text-fg hover:underline">{endpointName}</Link>
      </Td>
      <Td className="tabular font-mono text-fg">{100 - policy.errorBudgetPercent}%</Td>
      <Td className="text-fg-secondary">{PERIODS.find((period) => period.hours === policy.periodHours)?.label ?? `${policy.periodHours}h`}</Td>
      <Td>{burn.data ? <BurnBar burnRate={burn.data.currentBurnRate} threshold={burn.data.threshold} exceeded={burn.data.thresholdExceeded} /> : <Skeleton className="h-2 w-40" />}</Td>
      <Td align="right" className={`tabular font-mono ${remaining !== null && remaining < 0 ? 'text-down' : 'text-fg'}`}>{formatPercent(remaining, 1)}</Td>
      <Td>{burn.data && (burn.data.thresholdExceeded ? <Badge tone="down" pulse>Burning</Badge> : <Badge tone="healthy">OK</Badge>)}</Td>
      <Td align="right">
        <Button variant="ghost" size="sm" onClick={onDelete} aria-label={`Delete policy for ${endpointName}`}><Trash2 className="h-3.5 w-3.5" /></Button>
      </Td>
    </Tr>
  );
}

export function SlaPolicies() {
  const workspaceId = useWorkspaceId();
  const queryClient = useQueryClient();
  const endpoints = useEndpoints(workspaceId);
  const endpointName = useEndpointNames(endpoints.data);
  const policies = useQuery({ queryKey: ['sla', 'policies', workspaceId], queryFn: () => slaApi.policies(workspaceId) });
  const [creating, setCreating] = useState(false);
  const [endpointId, setEndpointId] = useState<number | ''>('');
  const [objective, setObjective] = useState('99.9');
  const [periodHours, setPeriodHours] = useState(720);

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ['sla'] });
  const create = useMutation({
    mutationFn: () => slaApi.create({
      workspaceId,
      endpointId: Number(endpointId),
      // Rounded so 99.9 becomes a 0.1 budget rather than 0.09999999999999432.
      errorBudgetPercent: Math.round((100 - Number(objective)) * 1e6) / 1e6,
      periodHours,
    }),
    onSuccess: async () => {
      await invalidate();
      setCreating(false);
    },
  });
  const remove = useMutation({ mutationFn: slaApi.remove, onSuccess: invalidate });

  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };
  const error = create.error instanceof ApiError ? create.error : null;

  return (
    <>
      <PageHeader
        title="SLA Policies"
        description="Error budgets per endpoint, and how fast the last hour is spending them."
        actions={<Button onClick={() => { create.reset(); setCreating(true); }}><Plus className="h-4 w-4" /> New policy</Button>}
      />
      <Card className="overflow-hidden">
        {policies.isError ? (
          <ErrorState error={policies.error} onRetry={() => void policies.refetch()} />
        ) : policies.isLoading ? (
          <SkeletonRows columns={6} />
        ) : (policies.data?.length ?? 0) === 0 ? (
          <EmptyState icon={Gauge} title="No SLA policies" description="Set an objective such as 99.9% over 30 days to track its error budget." action={<Button onClick={() => setCreating(true)}>New policy</Button>} />
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Endpoint</Th>
                <Th>Objective</Th>
                <Th>Period</Th>
                <Th>Burn rate (1h)</Th>
                <Th align="right">Budget left</Th>
                <Th>Threshold</Th>
                <Th><span className="sr-only">Actions</span></Th>
              </tr>
            </thead>
            <tbody>
              {policies.data?.map((policy) => (
                <PolicyRow key={policy.policyId} policy={policy} endpointName={endpointName(policy.endpointId)} onDelete={() => remove.mutate(policy.policyId)} />
              ))}
            </tbody>
          </Table>
        )}
      </Card>
      <p className="mt-3 text-xs text-fg-muted">
        A policy is in breach when both the 1 hour and 5 minute burn rates reach its threshold, which for 30 days is 14.4x: two percent of the budget spent in one hour.
      </p>

      <Dialog
        open={creating}
        onClose={() => setCreating(false)}
        title="New SLA policy"
        footer={
          <>
            <Button variant="secondary" onClick={() => setCreating(false)}>Cancel</Button>
            <Button type="submit" form="policy-form" disabled={create.isPending || endpointId === ''}>{create.isPending ? 'Creating' : 'Create policy'}</Button>
          </>
        }
      >
        <form id="policy-form" onSubmit={submit} className="space-y-4" noValidate>
          <Field label="Endpoint" error={error?.fieldMessage('endpointId')}>
            {(id) => (
              <Select id={id} value={endpointId} onChange={(event) => setEndpointId(event.target.value === '' ? '' : Number(event.target.value))}>
                <option value="">Select an endpoint</option>
                {endpoints.data?.map((endpoint) => <option key={endpoint.id} value={endpoint.id}>{endpoint.name}</option>)}
              </Select>
            )}
          </Field>
          <div className="grid grid-cols-2 gap-4">
            <Field label="Objective (%)" hint="Share of checks that must succeed" error={error?.fieldMessage('errorBudgetPercent')}>
              {(id, describedBy) => <Input id={id} aria-describedby={describedBy} type="number" step="0.01" min="0" max="99.999" className="font-mono" value={objective} onChange={(event) => setObjective(event.target.value)} />}
            </Field>
            <Field label="Period" error={error?.fieldMessage('periodHours')}>
              {(id) => (
                <Select id={id} value={periodHours} onChange={(event) => setPeriodHours(Number(event.target.value))}>
                  {PERIODS.map((period) => <option key={period.hours} value={period.hours}>{period.label}</option>)}
                </Select>
              )}
            </Field>
          </div>
          {error && error.fieldErrors.length === 0 && <p role="alert" className="rounded-md border border-down/30 bg-down/10 px-3 py-2 text-xs text-down">{error.message}</p>}
        </form>
      </Dialog>
    </>
  );
}
