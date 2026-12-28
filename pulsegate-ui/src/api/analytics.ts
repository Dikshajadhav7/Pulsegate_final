import { api } from '@/api/client';
import type { BurnRateStatus, ChainResult, EndpointSummary, ProbeResult, SeriesPoint, SlaPolicy, Trends } from '@/types/api';

export const analyticsApi = {
  summary: (workspaceId: number) => api.get<EndpointSummary[]>('/api/analytics/summary', { workspaceId }),
  trends: (endpointId: number, period: string) => api.get<Trends>('/api/analytics/trends', { endpointId, period }),
  series: (endpointId: number, period: string) => api.get<SeriesPoint[]>('/api/analytics/series', { endpointId, period }),
  results: (endpointId: number, from?: string, to?: string) => api.get<ProbeResult[]>('/api/analytics/results', { endpointId, from, to }),
  chains: (endpointId: number, limit = 20) => api.get<ChainResult[]>('/api/analytics/chains', { endpointId, limit }),
};

export interface CreatePolicyInput {
  workspaceId: number;
  endpointId: number;
  errorBudgetPercent: number;
  periodHours: number;
}

export const slaApi = {
  policies: (workspaceId: number) => api.get<SlaPolicy[]>('/api/sla/policies', { workspaceId }),
  create: (input: CreatePolicyInput) => api.post<{ policyId: number }>('/api/sla/policies', input),
  remove: (policyId: number) => api.delete(`/api/sla/policies/${policyId}`),
  burnRate: (policyId: number) => api.get<BurnRateStatus>('/api/sla/burnrate', { policyId }),
};
