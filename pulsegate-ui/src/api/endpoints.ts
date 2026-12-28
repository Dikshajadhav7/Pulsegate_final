import { api } from '@/api/client';
import type { ChainStep, Endpoint, EndpointInput, ManualProbeResult } from '@/types/api';

export interface ChainStepInput {
  stepOrder: number;
  url: string;
  method: string;
  extractor: string | null;
  expectedStatus: number;
  headers: Record<string, string>;
}

export const endpointsApi = {
  list: (workspaceId: number) => api.get<Endpoint[]>('/api/endpoints', { workspaceId }),
  get: (endpointId: number) => api.get<Endpoint>(`/api/endpoints/${endpointId}`),
  create: (workspaceId: number, input: EndpointInput) => api.post<{ endpointId: number }>('/api/endpoints', { workspaceId, ...input }),
  update: (endpointId: number, input: EndpointInput) => api.put<Endpoint>(`/api/endpoints/${endpointId}`, input),
  remove: (endpointId: number) => api.delete(`/api/endpoints/${endpointId}`),
  probe: (endpointId: number) => api.post<ManualProbeResult>(`/api/endpoints/${endpointId}/probe`),
  chain: (endpointId: number) => api.get<ChainStep[]>(`/api/endpoints/${endpointId}/chain`),
  replaceChain: (endpointId: number, steps: ChainStepInput[]) => api.post<ChainStep[]>(`/api/endpoints/${endpointId}/chain`, steps),
};
