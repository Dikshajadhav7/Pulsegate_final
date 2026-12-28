import clsx from 'clsx';
import { Card } from '@/components/common/Card';

export function Skeleton({ className }: { className?: string }) {
  return <div aria-hidden className={clsx('skeleton', className)} />;
}

export function SkeletonCard({ lines = 3, className }: { lines?: number; className?: string }) {
  return (
    <Card className={clsx('p-5', className)} aria-busy>
      <Skeleton className="h-4 w-1/3" />
      <div className="mt-4 space-y-2.5">
        {Array.from({ length: lines }, (_, index) => (
          <Skeleton key={index} className={clsx('h-3', index === lines - 1 ? 'w-2/3' : 'w-full')} />
        ))}
      </div>
    </Card>
  );
}

export function SkeletonRows({ rows = 6, columns = 5 }: { rows?: number; columns?: number }) {
  return (
    <div aria-busy className="divide-y divide-transparent">
      {Array.from({ length: rows }, (_, row) => (
        <div key={row} className={clsx('flex items-center gap-6 px-5 py-3.5', row % 2 === 0 ? 'bg-elevated' : 'bg-base')}>
          {Array.from({ length: columns }, (_, column) => (
            <Skeleton key={column} className={clsx('h-3', column === 0 ? 'w-48' : 'w-20')} />
          ))}
        </div>
      ))}
    </div>
  );
}
