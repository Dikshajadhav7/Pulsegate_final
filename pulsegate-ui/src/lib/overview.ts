import type { Endpoint, EndpointSummary, ProbeStatus } from '@/types/api';

export interface EndpointRow {
  endpoint: Endpoint;
  summary: EndpointSummary | undefined;
}

export interface OverviewStats {
  /** Uptime across all checks in the window, so a busy endpoint weighs more than a rarely probed one. */
  uptimePercent: number | null;
  avgLatency: number | null;
  counts: Record<ProbeStatus | 'PENDING', number>;
  total: number;
}

export function joinSummaries(endpoints: Endpoint[], summaries: EndpointSummary[]): EndpointRow[] {
  const byId = new Map(summaries.map((summary) => [summary.endpointId, summary]));
  return endpoints.map((endpoint) => ({ endpoint, summary: byId.get(endpoint.id) }));
}

export function computeStats(rows: EndpointRow[]): OverviewStats {
  const counts: OverviewStats['counts'] = { UP: 0, DEGRADED: 0, DOWN: 0, PENDING: 0 };
  let checks = 0;
  let healthyChecks = 0;
  let latencyWeight = 0;
  let latencyTotal = 0;

  for (const { summary } of rows) {
    counts[summary?.lastStatus ?? 'PENDING'] += 1;
    if (!summary || summary.totalChecks === 0) continue;
    checks += summary.totalChecks;
    if (summary.uptimePercent !== null) {
      healthyChecks += (summary.uptimePercent / 100) * summary.totalChecks;
    }
    if (summary.avgLatency !== null) {
      latencyTotal += summary.avgLatency * summary.totalChecks;
      latencyWeight += summary.totalChecks;
    }
  }

  return {
    uptimePercent: checks === 0 ? null : (healthyChecks / checks) * 100,
    avgLatency: latencyWeight === 0 ? null : latencyTotal / latencyWeight,
    counts,
    total: rows.length,
  };
}

const severityOrder: Record<ProbeStatus | 'PENDING', number> = { DOWN: 0, DEGRADED: 1, PENDING: 2, UP: 3 };

/** Problems first, then by name, so the cards that need attention are the ones seen first. */
export function sortByAttention(rows: EndpointRow[]): EndpointRow[] {
  return [...rows].sort((left, right) => {
    const bySeverity = severityOrder[left.summary?.lastStatus ?? 'PENDING'] - severityOrder[right.summary?.lastStatus ?? 'PENDING'];
    return bySeverity !== 0 ? bySeverity : left.endpoint.name.localeCompare(right.endpoint.name);
  });
}
