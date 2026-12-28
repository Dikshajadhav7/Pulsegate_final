import { useQuery } from '@tanstack/react-query';
import { incidentsApi } from '@/api/alerts';
import { analyticsApi } from '@/api/analytics';
import { endpointsApi } from '@/api/endpoints';
import type { IncidentStatus } from '@/types/api';

/** Live views refresh at roughly the fastest probe frequency; faster polling would only re-read the same minute. */
export const LIVE_REFRESH_MS = 30_000;

export const queryKeys = {
  endpoints: (workspaceId: number) => ['endpoints', workspaceId] as const,
  endpoint: (endpointId: number) => ['endpoint', endpointId] as const,
  summary: (workspaceId: number) => ['analytics', 'summary', workspaceId] as const,
  incidents: (workspaceId: number, status?: IncidentStatus) => ['incidents', workspaceId, status ?? 'ALL'] as const,
};

export function useEndpoints(workspaceId: number) {
  return useQuery({
    queryKey: queryKeys.endpoints(workspaceId),
    queryFn: () => endpointsApi.list(workspaceId),
  });
}

export function useWorkspaceSummary(workspaceId: number) {
  return useQuery({
    queryKey: queryKeys.summary(workspaceId),
    queryFn: () => analyticsApi.summary(workspaceId),
    refetchInterval: LIVE_REFRESH_MS,
  });
}

export function useIncidents(workspaceId: number, status?: IncidentStatus) {
  return useQuery({
    queryKey: queryKeys.incidents(workspaceId, status),
    queryFn: () => incidentsApi.list(workspaceId, status),
    refetchInterval: LIVE_REFRESH_MS,
  });
}
