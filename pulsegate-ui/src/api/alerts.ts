import { api } from '@/api/client';
import type { AlertCondition, AlertRule, AlertRuleInput, Incident, IncidentDetail, IncidentStatus, RuleTestResult } from '@/types/api';

export interface RuleTestInput {
  condition: AlertCondition;
  threshold: number;
  sample: {
    status?: string;
    httpCode?: number;
    latencyMs?: number;
    burnRate?: number;
    thresholdExceeded?: boolean;
  };
}

export const alertsApi = {
  rules: (workspaceId: number) => api.get<AlertRule[]>('/api/alerts/rules', { workspaceId }),
  createRule: (workspaceId: number, input: AlertRuleInput) => api.post<{ ruleId: number }>('/api/alerts/rules', { workspaceId, ...input }),
  updateRule: (ruleId: number, input: AlertRuleInput) => api.put<AlertRule>(`/api/alerts/rules/${ruleId}`, input),
  deleteRule: (ruleId: number) => api.delete(`/api/alerts/rules/${ruleId}`),
  testRule: (input: RuleTestInput) => api.post<RuleTestResult>('/api/alerts/rules/test', input),
};

export const incidentsApi = {
  list: (workspaceId: number, status?: IncidentStatus, limit = 100) => api.get<Incident[]>('/api/incidents', { workspaceId, status, limit }),
  get: (incidentId: number) => api.get<IncidentDetail>(`/api/incidents/${incidentId}`),
  resolve: (incidentId: number) => api.patch<Incident>(`/api/incidents/${incidentId}/resolve`),
};
