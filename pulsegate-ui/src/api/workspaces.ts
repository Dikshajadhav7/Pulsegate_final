import { api } from '@/api/client';
import type { ApiKey, CreatedApiKey, Workspace, WorkspaceMember } from '@/types/api';

export const workspacesApi = {
  list: () => api.get<Workspace[]>('/api/workspaces'),
  create: (name: string) => api.post<{ workspaceId: number }>('/api/workspaces', { name }),
  members: (workspaceId: number) => api.get<WorkspaceMember[]>(`/api/workspaces/${workspaceId}/members`),
  keys: (workspaceId: number) => api.get<ApiKey[]>(`/api/workspaces/${workspaceId}/keys`),
  createKey: (workspaceId: number, name: string, expiresInDays: number | null) =>
    api.post<CreatedApiKey>(`/api/workspaces/${workspaceId}/keys`, { name, expiresInDays }),
  deleteKey: (workspaceId: number, keyId: number) => api.delete(`/api/workspaces/${workspaceId}/keys/${keyId}`),
};
