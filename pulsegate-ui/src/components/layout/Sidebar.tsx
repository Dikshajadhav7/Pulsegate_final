import clsx from 'clsx';
import { Activity, BellRing, Gauge, LayoutDashboard, Settings, Siren, type LucideIcon } from 'lucide-react';
import { NavLink } from 'react-router-dom';

interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
}

const primary: NavItem[] = [
  { to: '/', label: 'Overview', icon: LayoutDashboard },
  { to: '/endpoints', label: 'Endpoints', icon: Activity },
  { to: '/incidents', label: 'Incidents', icon: Siren },
  { to: '/sla', label: 'SLA Policies', icon: Gauge },
  { to: '/alerts', label: 'Alert Rules', icon: BellRing },
];

const secondary: NavItem[] = [{ to: '/settings', label: 'Settings', icon: Settings }];

function Item({ item }: { item: NavItem }) {
  const Icon = item.icon;
  return (
    <NavLink
      to={item.to}
      end={item.to === '/'}
      className={({ isActive }) =>
        clsx(
          'group flex h-9 items-center gap-3 border-l-2 pl-[14px] pr-3 text-sm transition-colors duration-hover',
          isActive
            ? 'border-healthy bg-elevated font-medium text-fg'
            : 'border-transparent text-fg-secondary hover:bg-elevated/60 hover:text-fg',
        )
      }
    >
      <Icon className="h-4 w-4 shrink-0" strokeWidth={1.75} />
      {item.label}
    </NavLink>
  );
}

export function Sidebar() {
  return (
    <aside className="fixed inset-y-0 left-0 z-20 flex w-sidebar flex-col border-r border-line bg-base">
      <div className="flex h-14 items-center gap-2.5 px-4">
        <svg viewBox="0 0 32 32" className="h-6 w-6" aria-hidden>
          <rect width="32" height="32" rx="8" fill="#18181b" />
          <path d="M5 17h6l3-8 4 14 3-6h6" fill="none" stroke="#10b981" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
        <span className="text-[15px] font-semibold tracking-tight text-fg">PulseGate</span>
      </div>
      <nav aria-label="Primary" className="mt-2 flex flex-1 flex-col">
        <div className="space-y-0.5">
          {primary.map((item) => (
            <Item key={item.to} item={item} />
          ))}
        </div>
        <div className="mt-auto space-y-0.5 pb-4">
          {secondary.map((item) => (
            <Item key={item.to} item={item} />
          ))}
        </div>
      </nav>
    </aside>
  );
}
