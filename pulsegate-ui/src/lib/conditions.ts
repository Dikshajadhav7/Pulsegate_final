import type { AlertCondition } from '@/types/api';

export type SignalSource = 'PROBE' | 'CHAIN' | 'BURN_RATE';

export interface ConditionMeta {
  label: string;
  description: string;
  source: SignalSource;
  /** What the threshold means for this condition, or null when it takes none. */
  threshold: { label: string; unit: string; required: boolean; placeholder: string } | null;
}

/** Mirrors the alert engine's AlertCondition so the builder only offers what the server accepts. */
export const CONDITIONS: Record<AlertCondition, ConditionMeta> = {
  DOWN: { label: 'Endpoint down', description: 'The check failed for any reason, including timeouts.', source: 'PROBE', threshold: null },
  HTTP_500: { label: 'Server error (5xx)', description: 'The endpoint answered with a 5xx status.', source: 'PROBE', threshold: null },
  HTTP_4XX: { label: 'Client error (4xx)', description: 'The endpoint answered with a 4xx status.', source: 'PROBE', threshold: null },
  LATENCY: {
    label: 'Latency above',
    description: 'The response took longer than the threshold.',
    source: 'PROBE',
    threshold: { label: 'Threshold', unit: 'ms', required: true, placeholder: '1000' },
  },
  CHAIN_FAILURE: { label: 'Chain probe failed', description: 'A multi-step chain did not complete with every step up.', source: 'CHAIN', threshold: null },
  BURN_RATE: {
    label: 'SLA burn rate',
    description: "An SLA policy is spending its budget too fast. Leave the threshold at 0 to use the policy's own verdict.",
    source: 'BURN_RATE',
    threshold: { label: 'Minimum burn rate', unit: 'x', required: false, placeholder: '0' },
  },
};

export const CONDITION_ORDER: AlertCondition[] = ['DOWN', 'HTTP_500', 'HTTP_4XX', 'LATENCY', 'CHAIN_FAILURE', 'BURN_RATE'];

export function conditionLabel(condition: AlertCondition, threshold: number): string {
  if (condition === 'LATENCY') return `LATENCY>${threshold}`;
  if (condition === 'BURN_RATE') return threshold === 0 ? 'BURN_RATE' : `BURN_RATE>=${threshold}`;
  return condition;
}
