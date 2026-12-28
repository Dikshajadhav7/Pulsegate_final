import { useQuery } from '@tanstack/react-query';
import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import { workspacesApi } from '@/api/workspaces';
import { useAuth } from '@/lib/auth';
import type { Workspace } from '@/types/api';

const STORAGE_KEY = 'pulsegate.workspace';

interface WorkspaceState {
  workspaces: Workspace[];
  current: Workspace | null;
  isLoading: boolean;
  select: (workspaceId: number) => void;
}

const WorkspaceContext = createContext<WorkspaceState | null>(null);

export function WorkspaceProvider({ children }: { children: ReactNode }) {
  const { isAuthenticated } = useAuth();
  const [selectedId, setSelectedId] = useState<number | null>(() => {
    const stored = localStorage.getItem(STORAGE_KEY);
    return stored ? Number(stored) : null;
  });

  const { data: workspaces = [], isLoading } = useQuery({
    queryKey: ['workspaces'],
    queryFn: workspacesApi.list,
    enabled: isAuthenticated,
    staleTime: 60_000,
  });

  const select = useCallback((workspaceId: number) => {
    localStorage.setItem(STORAGE_KEY, String(workspaceId));
    setSelectedId(workspaceId);
  }, []);

  // Falls back to the first workspace when the remembered one is gone, for
  // example after signing in as a different user on the same browser.
  const current = useMemo(
    () => workspaces.find((workspace) => workspace.id === selectedId) ?? workspaces[0] ?? null,
    [workspaces, selectedId],
  );

  const value = useMemo<WorkspaceState>(() => ({ workspaces, current, isLoading, select }), [workspaces, current, isLoading, select]);
  return <WorkspaceContext.Provider value={value}>{children}</WorkspaceContext.Provider>;
}

export function useWorkspace(): WorkspaceState {
  const context = useContext(WorkspaceContext);
  if (!context) {
    throw new Error('useWorkspace must be used inside WorkspaceProvider');
  }
  return context;
}

/** For pages that only render inside a selected workspace; the shell guarantees one exists. */
export function useWorkspaceId(): number {
  const { current } = useWorkspace();
  if (!current) {
    throw new Error('No workspace selected');
  }
  return current.id;
}
