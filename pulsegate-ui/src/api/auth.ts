import { api } from '@/api/client';
import type { CurrentUser, Token } from '@/types/api';

export const authApi = {
  login: (email: string, password: string) => api.post<Token>('/api/auth/login', { email, password }),
  register: (email: string, password: string) => api.post<{ userId: number }>('/api/auth/register', { email, password }),
  /** Reissues the token; needed after joining or creating a workspace, whose id travels in the token. */
  refresh: () => api.post<Token>('/api/auth/token'),
  me: () => api.get<CurrentUser>('/api/auth/me'),
};
