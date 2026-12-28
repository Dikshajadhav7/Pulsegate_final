import { useQueryClient } from '@tanstack/react-query';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { authApi } from '@/api/auth';
import { configureClient } from '@/api/client';
import { isExpired, tokenExpiry } from '@/lib/token';

const STORAGE_KEY = 'pulsegate.token';

interface AuthState {
  token: string | null;
  isAuthenticated: boolean;
  signIn: (email: string, password: string) => Promise<void>;
  signOut: () => void;
  refresh: () => Promise<void>;
}

const AuthContext = createContext<AuthState | null>(null);

/**
 * Session storage rather than local storage: the token survives a reload but
 * not the tab, which bounds how long a forgotten session stays usable on a
 * shared machine.
 */
function readStoredToken(): string | null {
  const stored = sessionStorage.getItem(STORAGE_KEY);
  return stored && !isExpired(stored) ? stored : null;
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [token, setToken] = useState<string | null>(readStoredToken);
  // The client reads the token through this ref, updated before React
  // re-renders. Wiring it in an effect would be too late: child effects run
  // first, so the first queries would go out unauthenticated.
  const tokenRef = useRef(token);
  const signOutRef = useRef<() => void>(() => {});

  const store = useCallback((next: string | null) => {
    if (next) {
      sessionStorage.setItem(STORAGE_KEY, next);
    } else {
      sessionStorage.removeItem(STORAGE_KEY);
    }
    tokenRef.current = next;
    setToken(next);
  }, []);

  const signOut = useCallback(() => {
    store(null);
    queryClient.clear();
  }, [queryClient, store]);
  signOutRef.current = signOut;

  // A lazy state initialiser runs once, during the first render.
  useState(() =>
    configureClient(
      () => tokenRef.current,
      () => signOutRef.current(),
    ),
  );

  useEffect(() => {
    if (!token) return;
    const expiry = tokenExpiry(token);
    if (expiry === null) return;
    const timer = window.setTimeout(signOut, Math.max(0, expiry - Date.now()));
    return () => window.clearTimeout(timer);
  }, [token, signOut]);

  const signIn = useCallback(
    async (email: string, password: string) => {
      const response = await authApi.login(email, password);
      queryClient.clear();
      store(response.accessToken);
    },
    [queryClient, store],
  );

  const refresh = useCallback(async () => {
    const response = await authApi.refresh();
    store(response.accessToken);
    await queryClient.invalidateQueries();
  }, [queryClient, store]);

  const value = useMemo<AuthState>(
    () => ({ token, isAuthenticated: token !== null, signIn, signOut, refresh }),
    [token, signIn, signOut, refresh],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return context;
}
