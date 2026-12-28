import { useCountUp } from '@/hooks/useCountUp';

interface BurnRateGaugeProps {
  burnRate: number | null;
  threshold: number;
  exceeded: boolean;
}

const RADIUS = 52;
const ARC = Math.PI * RADIUS;

/**
 * Half-circle gauge scaled so the alerting threshold sits at the three
 * quarter mark: 1x (exactly on budget) and the threshold are both readable
 * whatever the period, and anything past the threshold visibly overflows.
 */
export function BurnRateGauge({ burnRate, threshold, exceeded }: BurnRateGaugeProps) {
  const animated = useCountUp(burnRate);
  const scaleMax = threshold / 0.75;
  const fraction = burnRate === null ? 0 : Math.min(1, (animated ?? 0) / scaleMax);
  const color = exceeded ? '#ef4444' : burnRate !== null && burnRate >= 1 ? '#f59e0b' : '#10b981';
  const thresholdAngle = Math.PI * (1 - 0.75);

  return (
    <div className="flex flex-col items-center">
      <svg viewBox="0 0 128 72" className="w-full max-w-[220px]" role="img" aria-label={`Burn rate ${burnRate?.toFixed(1) ?? 'unknown'}x`}>
        <path d={`M 12 64 A ${RADIUS} ${RADIUS} 0 0 1 116 64`} fill="none" stroke="#27272a" strokeWidth="10" strokeLinecap="round" />
        <path
          d={`M 12 64 A ${RADIUS} ${RADIUS} 0 0 1 116 64`}
          fill="none"
          stroke={color}
          strokeWidth="10"
          strokeLinecap="round"
          strokeDasharray={`${fraction * ARC} ${ARC}`}
          style={{ transition: 'stroke 300ms ease, stroke-dasharray 300ms ease' }}
        />
        <line
          x1={64 + Math.cos(thresholdAngle) * (RADIUS - 9)}
          y1={64 - Math.sin(thresholdAngle) * (RADIUS - 9)}
          x2={64 + Math.cos(thresholdAngle) * (RADIUS + 9)}
          y2={64 - Math.sin(thresholdAngle) * (RADIUS + 9)}
          stroke="#fafafa"
          strokeOpacity="0.6"
          strokeWidth="1.5"
        />
      </svg>
      <div className="-mt-7 text-center">
        <div className="tabular font-mono text-2xl font-medium text-fg">{burnRate === null ? '--' : `${(animated ?? 0).toFixed(1)}x`}</div>
        <div className="mt-0.5 text-xs text-fg-muted">threshold {threshold.toFixed(1)}x</div>
      </div>
    </div>
  );
}
