import clsx from 'clsx';
import type { ReactNode } from 'react';
import type { ProbeStatus } from '@/types/api';

type Tone = 'healthy' | 'degraded' | 'down' | 'neutral' | 'info';

const tones: Record<Tone, { pill: string; dot: string }> = {
  healthy: { pill: 'bg-healthy/10 text-healthy', dot: 'bg-healthy' },
  degraded: { pill: 'bg-degraded/10 text-degraded', dot: 'bg-degraded' },
  down: { pill: 'bg-down/10 text-down', dot: 'bg-down' },
  neutral: { pill: 'bg-panel text-fg-secondary', dot: 'bg-fg-muted' },
  info: { pill: 'bg-interactive/10 text-interactive', dot: 'bg-interactive' },
};

const statusTone: Record<ProbeStatus, Tone> = { UP: 'healthy', DEGRADED: 'degraded', DOWN: 'down' };
const statusLabel: Record<ProbeStatus, string> = { UP: 'Healthy', DEGRADED: 'Degraded', DOWN: 'Down' };

export function Badge({ tone, children, pulse = false }: { tone: Tone; children: ReactNode; pulse?: boolean }) {
  const style = tones[tone];
  return (
    <span
      className={clsx(
        'inline-flex items-center gap-1.5 whitespace-nowrap rounded-full px-2 py-0.5 text-xs font-medium transition-colors duration-status',
        style.pill,
      )}
    >
      <span className="relative flex h-1.5 w-1.5">
        {pulse && <span className={clsx('absolute inline-flex h-full w-full animate-ping rounded-full opacity-60', style.dot)} />}
        <span className={clsx('relative inline-flex h-1.5 w-1.5 rounded-full transition-colors duration-status', style.dot)} />
      </span>
      {children}
    </span>
  );
}

/** Probe status as a pill. An endpoint that has never reported shows as pending rather than as down. */
export function StatusBadge({ status }: { status: ProbeStatus | null | undefined }) {
  if (!status) {
    return <Badge tone="neutral">Pending</Badge>;
  }
  return (
    <Badge tone={statusTone[status]} pulse={status === 'DOWN'}>
      {statusLabel[status]}
    </Badge>
  );
}

export function statusColor(status: ProbeStatus | null | undefined): string {
  if (status === 'UP') return '#10b981';
  if (status === 'DEGRADED') return '#f59e0b';
  if (status === 'DOWN') return '#ef4444';
  return '#71717a';
}
