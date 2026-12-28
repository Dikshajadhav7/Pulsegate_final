import { Outlet, useLocation } from 'react-router-dom';
import { Sidebar } from '@/components/layout/Sidebar';
import { TopBar } from '@/components/layout/TopBar';
import { WorkspaceOnboarding } from '@/components/layout/WorkspaceOnboarding';
import { SkeletonCard } from '@/components/common/SkeletonCard';
import { useWorkspace } from '@/lib/workspace';

export function AppShell() {
  const location = useLocation();
  const { current, isLoading } = useWorkspace();

  return (
    <div className="min-h-screen">
      <Sidebar />
      <div className="pl-sidebar">
        <TopBar />
        {/* Keyed by path so each navigation replays the fade instead of only the first. */}
        <main key={location.pathname} className="mx-auto max-w-[1400px] animate-fade-in px-8 py-8">
          {isLoading ? (
            <div className="grid grid-cols-3 gap-4">
              <SkeletonCard />
              <SkeletonCard />
              <SkeletonCard />
            </div>
          ) : current ? (
            <Outlet />
          ) : (
            <WorkspaceOnboarding />
          )}
        </main>
      </div>
    </div>
  );
}
