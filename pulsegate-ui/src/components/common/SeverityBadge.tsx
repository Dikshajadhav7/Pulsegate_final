import { Badge } from '@/components/common/StatusBadge';
import type { Severity } from '@/types/api';

const tone = { CRITICAL: 'down', HIGH: 'down', MEDIUM: 'degraded', LOW: 'info' } as const;
const label: Record<Severity, string> = { CRITICAL: 'Critical', HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' };

export function SeverityBadge({ severity }: { severity: Severity }) {
  return (
    <Badge tone={tone[severity]} pulse={severity === 'CRITICAL'}>
      {label[severity]}
    </Badge>
  );
}

export function useEndpointNames(endpoints: { id: number; name: string }[] | undefined): (endpointId: number) => string {
  const names = new Map((endpoints ?? []).map((endpoint) => [endpoint.id, endpoint.name]));
  return (endpointId) => names.get(endpointId) ?? `Endpoint ${endpointId}`;
}
