import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import clsx from 'clsx';
import { BellRing, Pencil, Plus, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { alertsApi } from '@/api/alerts';
import { RuleForm } from '@/components/alerts/RuleForm';
import { Button } from '@/components/common/Button';
import { Card } from '@/components/common/Card';
import { PageHeader } from '@/components/common/PageHeader';
import { SeverityBadge, useEndpointNames } from '@/components/common/SeverityBadge';
import { SkeletonRows } from '@/components/common/SkeletonCard';
import { EmptyState, ErrorState } from '@/components/common/States';
import { Badge } from '@/components/common/StatusBadge';
import { Table, Td, Th, Tr } from '@/components/common/Table';
import { useEndpoints } from '@/hooks/queries';
import { CONDITIONS } from '@/lib/conditions';
import { useWorkspaceId } from '@/lib/workspace';
import type { AlertRule } from '@/types/api';

export function AlertRules() {
  const workspaceId = useWorkspaceId();
  const queryClient = useQueryClient();
  const [params] = useSearchParams();
  const highlighted = Number(params.get('rule'));
  const endpoints = useEndpoints(workspaceId);
  const endpointName = useEndpointNames(endpoints.data);
  const rules = useQuery({ queryKey: ['alert-rules', workspaceId], queryFn: () => alertsApi.rules(workspaceId) });
  const [editing, setEditing] = useState<AlertRule | 'new' | null>(null);

  const remove = useMutation({
    mutationFn: alertsApi.deleteRule,
    onSuccess: () => Promise.all([
      queryClient.invalidateQueries({ queryKey: ['alert-rules', workspaceId] }),
      queryClient.invalidateQueries({ queryKey: ['incidents'] }),
    ]),
  });

  return (
    <>
      <PageHeader
        title="Alert Rules"
        description="Conditions that open incidents and notify the workspace by email."
        actions={<Button onClick={() => setEditing('new')}><Plus className="h-4 w-4" /> New rule</Button>}
      />
      <Card className="overflow-hidden">
        {rules.isError ? (
          <ErrorState error={rules.error} onRetry={() => void rules.refetch()} />
        ) : rules.isLoading ? (
          <SkeletonRows columns={6} />
        ) : (rules.data?.length ?? 0) === 0 ? (
          <EmptyState icon={BellRing} title="No alert rules" description="Without rules, failures are recorded but nobody is told." action={<Button onClick={() => setEditing('new')}>New rule</Button>} />
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Condition</Th>
                <Th>Endpoint</Th>
                <Th>Fires after</Th>
                <Th>Severity</Th>
                <Th>State</Th>
                <Th><span className="sr-only">Actions</span></Th>
              </tr>
            </thead>
            <tbody>
              {rules.data?.map((rule) => (
                <Tr key={rule.id} className={clsx(rule.id === highlighted && 'ring-1 ring-inset ring-interactive/60')}>
                  <Td>
                    <div className="font-mono text-xs text-fg">{rule.conditionLabel}</div>
                    <div className="mt-0.5 text-xs text-fg-muted">{CONDITIONS[rule.condition].label}</div>
                  </Td>
                  <Td className="text-fg">{endpointName(rule.endpointId)}</Td>
                  <Td className="text-fg-secondary">{rule.consecutiveChecks === 1 ? '1 check' : `${rule.consecutiveChecks} consecutive checks`}</Td>
                  <Td><SeverityBadge severity={rule.severity} /></Td>
                  <Td>{rule.active ? <Badge tone="healthy">Active</Badge> : <Badge tone="neutral">Paused</Badge>}</Td>
                  <Td align="right">
                    <div className="flex justify-end gap-1">
                      <Button variant="ghost" size="sm" onClick={() => setEditing(rule)} aria-label={`Edit rule ${rule.id}`}><Pencil className="h-3.5 w-3.5" /></Button>
                      <Button variant="ghost" size="sm" onClick={() => remove.mutate(rule.id)} aria-label={`Delete rule ${rule.id}`}><Trash2 className="h-3.5 w-3.5" /></Button>
                    </div>
                  </Td>
                </Tr>
              ))}
            </tbody>
          </Table>
        )}
      </Card>
      <RuleForm
        open={editing !== null}
        workspaceId={workspaceId}
        endpoints={endpoints.data ?? []}
        rule={editing === 'new' || editing === null ? undefined : editing}
        onClose={() => setEditing(null)}
      />
    </>
  );
}
