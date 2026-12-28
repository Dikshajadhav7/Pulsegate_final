import clsx from 'clsx';
import type { ReactNode } from 'react';
import { Card } from '@/components/common/Card';
import { Skeleton } from '@/components/common/SkeletonCard';
import { useCountUp } from '@/hooks/useCountUp';

interface StatCardProps {
  label: string;
  value: number | null | undefined;
  format: (value: number) => string;
  footnote?: ReactNode;
  tone?: 'default' | 'healthy' | 'degraded' | 'down';
  loading?: boolean;
}

const toneClass = {
  default: 'text-fg',
  healthy: 'text-healthy',
  degraded: 'text-degraded',
  down: 'text-down',
};

export function StatCard({ label, value, format, footnote, tone = 'default', loading = false }: StatCardProps) {
  const animated = useCountUp(value);
  return (
    <Card interactive className="p-5">
      <div className="text-xs font-medium text-fg-muted">{label}</div>
      {loading ? (
        <Skeleton className="mt-3 h-7 w-24" />
      ) : (
        <div className={clsx('tabular mt-2 font-mono text-2xl font-medium transition-colors duration-status', toneClass[tone])}>
          {value === null || value === undefined ? '--' : format(animated ?? 0)}
        </div>
      )}
      {footnote && <div className="mt-2 text-xs text-fg-muted">{footnote}</div>}
    </Card>
  );
}
