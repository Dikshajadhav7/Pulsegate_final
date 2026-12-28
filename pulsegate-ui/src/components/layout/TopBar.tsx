import { useQuery } from '@tanstack/react-query';
import { ChevronsUpDown, LogOut } from 'lucide-react';
import { authApi } from '@/api/auth';
import { Button } from '@/components/common/Button';
import { useAuth } from '@/lib/auth';
import { useWorkspace } from '@/lib/workspace';

export function TopBar() {
  const { signOut } = useAuth();
  const { workspaces, current, select } = useWorkspace();
  const { data: user } = useQuery({ queryKey: ['me'], queryFn: authApi.me, staleTime: Infinity });

  return (
    <header className="sticky top-0 z-10 flex h-14 items-center justify-between border-b border-line bg-base/90 px-8 backdrop-blur">
      <div className="relative flex items-center">
        <label htmlFor="workspace-switcher" className="sr-only">
          Workspace
        </label>
        <select
          id="workspace-switcher"
          value={current?.id ?? ''}
          onChange={(event) => select(Number(event.target.value))}
          className="h-8 appearance-none rounded-md border border-line bg-elevated pl-3 pr-8 text-sm font-medium text-fg transition-colors duration-hover hover:border-line-strong focus:outline-none"
        >
          {workspaces.map((workspace) => (
            <option key={workspace.id} value={workspace.id}>
              {workspace.name}
            </option>
          ))}
        </select>
        <ChevronsUpDown className="pointer-events-none absolute right-2.5 h-3.5 w-3.5 text-fg-muted" />
      </div>
      <div className="flex items-center gap-3">
        {user && <span className="text-xs text-fg-muted">{user.email}</span>}
        <Button variant="ghost" size="sm" onClick={signOut} aria-label="Sign out">
          <LogOut className="h-3.5 w-3.5" />
          Sign out
        </Button>
      </div>
    </header>
  );
}
