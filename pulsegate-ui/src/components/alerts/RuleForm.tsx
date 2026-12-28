import { useMutation, useQueryClient } from '@tanstack/react-query';
import clsx from 'clsx';
import { FlaskConical } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { alertsApi, type RuleTestInput } from '@/api/alerts';
import { ApiError } from '@/api/client';
import { Button } from '@/components/common/Button';
import { Dialog } from '@/components/common/Dialog';
import { Field, Input, Select } from '@/components/common/Field';
import { CONDITION_ORDER, CONDITIONS, conditionLabel } from '@/lib/conditions';
import type { AlertCondition, AlertRule, Endpoint, Severity } from '@/types/api';

const SEVERITIES: Severity[] = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];

interface RuleFormProps {
  open: boolean;
  workspaceId: number;
  endpoints: Endpoint[];
  rule?: AlertRule;
  onClose: () => void;
}

interface Draft {
  endpointId: number | '';
  condition: AlertCondition;
  threshold: string;
  consecutiveChecks: number;
  severity: Severity;
  active: boolean;
}

function initialDraft(rule?: AlertRule): Draft {
  return {
    endpointId: rule?.endpointId ?? '',
    condition: rule?.condition ?? 'DOWN',
    threshold: rule ? String(rule.threshold) : '',
    consecutiveChecks: rule?.consecutiveChecks ?? 1,
    severity: rule?.severity ?? 'HIGH',
    active: rule?.active ?? true,
  };
}

/** Sample observation for the dry run; only the fields the chosen condition reads are shown. */
interface Sample {
  status: string;
  httpCode: string;
  latencyMs: string;
  burnRate: string;
  thresholdExceeded: boolean;
}

function toTestInput(draft: Draft, sample: Sample): RuleTestInput {
  const number = (value: string) => (value.trim() === '' ? undefined : Number(value));
  return {
    condition: draft.condition,
    threshold: Number(draft.threshold || 0),
    sample: {
      status: sample.status,
      httpCode: number(sample.httpCode),
      latencyMs: number(sample.latencyMs),
      burnRate: number(sample.burnRate),
      thresholdExceeded: sample.thresholdExceeded,
    },
  };
}

export function RuleForm({ open, workspaceId, endpoints, rule, onClose }: RuleFormProps) {
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<Draft>(() => initialDraft(rule));
  const [sample, setSample] = useState<Sample>({ status: 'DOWN', httpCode: '503', latencyMs: '1540', burnRate: '20', thresholdExceeded: true });
  const ruleId = rule?.id;

  useEffect(() => {
    if (open) setDraft(initialDraft(rule));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, ruleId]);

  const save = useMutation({
    mutationFn: async () => {
      const input = {
        endpointId: Number(draft.endpointId),
        condition: draft.condition,
        threshold: Number(draft.threshold || 0),
        consecutiveChecks: draft.consecutiveChecks,
        severity: draft.severity,
        active: draft.active,
      };
      if (rule) {
        await alertsApi.updateRule(rule.id, input);
      } else {
        await alertsApi.createRule(workspaceId, input);
      }
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['alert-rules', workspaceId] });
      onClose();
    },
  });
  const test = useMutation({ mutationFn: () => alertsApi.testRule(toTestInput(draft, sample)) });

  const meta = CONDITIONS[draft.condition];
  const update = <K extends keyof Draft>(key: K, value: Draft[K]) => {
    setDraft((current) => ({ ...current, [key]: value }));
    test.reset();
  };
  const error = save.error instanceof ApiError ? save.error : null;
  const testError = test.error instanceof ApiError ? test.error : null;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    save.mutate();
  };

  return (
    <Dialog
      open={open}
      onClose={onClose}
      width="lg"
      title={rule ? `Edit rule #${rule.id}` : 'New alert rule'}
      description="A rule opens an incident once its condition breaches on the given number of consecutive checks, and resolves it on the first healthy one."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" form="rule-form" disabled={save.isPending || draft.endpointId === ''}>
            {save.isPending ? 'Saving' : rule ? 'Save rule' : 'Create rule'}
          </Button>
        </>
      }
    >
      <form id="rule-form" onSubmit={submit} className="space-y-4" noValidate>
        <Field label="Endpoint" error={error?.fieldMessage('endpointId')}>
          {(id) => (
            <Select id={id} value={draft.endpointId} onChange={(event) => update('endpointId', event.target.value === '' ? '' : Number(event.target.value))}>
              <option value="">Select an endpoint</option>
              {endpoints.map((endpoint) => <option key={endpoint.id} value={endpoint.id}>{endpoint.name}</option>)}
            </Select>
          )}
        </Field>

        <fieldset>
          <legend className="mb-1.5 text-xs font-medium text-fg-secondary">Condition</legend>
          <div className="grid grid-cols-2 gap-2 sm:grid-cols-3">
            {CONDITION_ORDER.map((condition) => (
              <button
                key={condition}
                type="button"
                aria-pressed={draft.condition === condition}
                onClick={() => {
                  update('condition', condition);
                  if (!CONDITIONS[condition].threshold) update('threshold', '');
                }}
                className={clsx(
                  'rounded-md border px-3 py-2 text-left text-xs transition-colors duration-hover',
                  draft.condition === condition ? 'border-healthy bg-healthy/10 text-fg' : 'border-line text-fg-secondary hover:border-line-strong',
                )}
              >
                {CONDITIONS[condition].label}
              </button>
            ))}
          </div>
          <p className="mt-2 text-xs text-fg-muted">{meta.description}</p>
        </fieldset>

        <div className="grid grid-cols-3 gap-4">
          {meta.threshold ? (
            <Field label={`${meta.threshold.label} (${meta.threshold.unit})`} error={error?.message.includes('threshold') ? error.message : error?.fieldMessage('threshold')}>
              {(id, describedBy) => (
                <Input id={id} aria-describedby={describedBy} type="number" min={0} className="font-mono" placeholder={meta.threshold?.placeholder}
                  value={draft.threshold} onChange={(event) => update('threshold', event.target.value)} />
              )}
            </Field>
          ) : (
            <div />
          )}
          <Field label="Consecutive checks" error={error?.fieldMessage('consecutiveChecks')}>
            {(id) => (
              <Input id={id} type="number" min={1} max={20} className="font-mono" value={draft.consecutiveChecks}
                onChange={(event) => update('consecutiveChecks', Math.max(1, Math.min(20, Number(event.target.value) || 1)))} />
            )}
          </Field>
          <Field label="Severity">
            {(id) => (
              <Select id={id} value={draft.severity} onChange={(event) => update('severity', event.target.value as Severity)}>
                {SEVERITIES.map((severity) => <option key={severity} value={severity}>{severity[0] + severity.slice(1).toLowerCase()}</option>)}
              </Select>
            )}
          </Field>
        </div>

        <label className="flex items-center gap-2 text-xs text-fg-secondary">
          <input type="checkbox" checked={draft.active} onChange={(event) => update('active', event.target.checked)} className="h-3.5 w-3.5 accent-healthy" />
          Active
        </label>

        <div className="rounded-card border border-line bg-base p-4">
          <div className="flex items-center justify-between">
            <div>
              <div className="text-xs font-medium text-fg">Test rule</div>
              <div className="mt-0.5 font-mono text-xs text-fg-muted">{conditionLabel(draft.condition, Number(draft.threshold || 0))}</div>
            </div>
            <Button variant="secondary" size="sm" onClick={() => test.mutate()} disabled={test.isPending}>
              <FlaskConical className="h-3.5 w-3.5" /> {test.isPending ? 'Testing' : 'Test'}
            </Button>
          </div>
          <div className="mt-3 grid grid-cols-3 gap-3">
            {meta.source === 'BURN_RATE' ? (
              <>
                <Field label="Burn rate">
                  {(id) => <Input id={id} type="number" className="font-mono" value={sample.burnRate} onChange={(event) => setSample({ ...sample, burnRate: event.target.value })} />}
                </Field>
                <label className="col-span-2 mt-6 flex items-center gap-2 text-xs text-fg-secondary">
                  <input type="checkbox" checked={sample.thresholdExceeded} onChange={(event) => setSample({ ...sample, thresholdExceeded: event.target.checked })} className="accent-healthy" />
                  Policy reports threshold exceeded
                </label>
              </>
            ) : (
              <>
                <Field label={meta.source === 'CHAIN' ? 'Chain status' : 'Probe status'}>
                  {(id) => (
                    <Select id={id} value={sample.status} onChange={(event) => setSample({ ...sample, status: event.target.value })}>
                      <option>UP</option><option>DEGRADED</option><option>DOWN</option>
                    </Select>
                  )}
                </Field>
                {meta.source === 'PROBE' && (
                  <>
                    <Field label="HTTP status">
                      {(id) => <Input id={id} type="number" className="font-mono" placeholder="none" value={sample.httpCode} onChange={(event) => setSample({ ...sample, httpCode: event.target.value })} />}
                    </Field>
                    <Field label="Latency (ms)">
                      {(id) => <Input id={id} type="number" className="font-mono" placeholder="none" value={sample.latencyMs} onChange={(event) => setSample({ ...sample, latencyMs: event.target.value })} />}
                    </Field>
                  </>
                )}
              </>
            )}
          </div>
          {test.data && (
            <p role="status" className={clsx('mt-3 animate-fade-in rounded-md px-3 py-2 text-xs', test.data.breached ? 'bg-down/10 text-down' : 'bg-healthy/10 text-healthy')}>
              {test.data.breached ? `Would breach: ${test.data.reason}` : 'Would not breach on this observation.'}
            </p>
          )}
          {testError && <p role="alert" className="mt-3 text-xs text-down">{testError.fieldErrors[0] ? `${testError.fieldErrors[0].field} ${testError.fieldErrors[0].message}` : testError.message}</p>}
        </div>

        {error && error.fieldErrors.length === 0 && !error.message.includes('threshold') && (
          <p role="alert" className="rounded-md border border-down/30 bg-down/10 px-3 py-2 text-xs text-down">{error.message}</p>
        )}
      </form>
    </Dialog>
  );
}
