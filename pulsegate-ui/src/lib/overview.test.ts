import { describe, expect, it } from 'vitest';
import { computeStats, joinSummaries, sortByAttention } from '@/lib/overview';
import type { Endpoint, EndpointSummary, ProbeStatus } from '@/types/api';

function endpoint(id: number, name: string): Endpoint {
  return {
    id,
    workspaceId: 1,
    name,
    url: `https://api.example.com/${name}`,
    method: 'GET',
    frequencyMinutes: 1,
    headers: {},
    expectedStatus: 200,
    extractor: null,
    createdAt: '2026-03-01T00:00:00Z',
    nextRunAt: null,
  };
}

function summary(endpointId: number, status: ProbeStatus, uptimePercent: number, totalChecks: number, avgLatency: number): EndpointSummary {
  return { endpointId, lastStatus: status, lastLatencyMs: avgLatency, lastCheckedAt: null, uptimePercent, avgLatency, totalChecks, sparkline: [] };
}

describe('computeStats', () => {
  it('weights uptime and latency by number of checks', () => {
    const rows = joinSummaries(
      [endpoint(1, 'busy'), endpoint(2, 'rare'), endpoint(3, 'new')],
      [summary(1, 'UP', 100, 1440, 100), summary(2, 'DOWN', 0, 24, 1000)],
    );

    const stats = computeStats(rows);

    expect(stats.uptimePercent).toBeCloseTo((1440 / 1464) * 100, 6);
    expect(stats.avgLatency).toBeCloseTo((1440 * 100 + 24 * 1000) / 1464, 6);
    expect(stats.counts).toEqual({ UP: 1, DEGRADED: 0, DOWN: 1, PENDING: 1 });
    expect(stats.total).toBe(3);
  });

  it('reports no uptime rather than 0% when nothing has been checked yet', () => {
    expect(computeStats(joinSummaries([endpoint(1, 'new')], [])).uptimePercent).toBeNull();
  });
});

describe('sortByAttention', () => {
  it('puts failing endpoints first and keeps names alphabetical within a status', () => {
    const rows = joinSummaries(
      [endpoint(1, 'billing'), endpoint(2, 'auth'), endpoint(3, 'search'), endpoint(4, 'checkout')],
      [summary(1, 'UP', 100, 10, 10), summary(2, 'UP', 100, 10, 10), summary(3, 'DEGRADED', 100, 10, 10), summary(4, 'DOWN', 0, 10, 10)],
    );

    expect(sortByAttention(rows).map((row) => row.endpoint.name)).toEqual(['checkout', 'search', 'auth', 'billing']);
  });
});
