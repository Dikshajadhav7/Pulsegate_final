import { Compass } from 'lucide-react';
import { Link, Route, Routes } from 'react-router-dom';
import { Button } from '@/components/common/Button';
import { EmptyState } from '@/components/common/States';
import { AppShell } from '@/components/layout/AppShell';
import { AlertRules } from '@/pages/AlertRules';
import { EndpointDetail } from '@/pages/EndpointDetail';
import { Endpoints } from '@/pages/Endpoints';
import { Incidents } from '@/pages/Incidents';
import { Overview } from '@/pages/Overview';
import { Settings } from '@/pages/Settings';
import { SignIn } from '@/pages/SignIn';
import { SlaPolicies } from '@/pages/SlaPolicies';
import { RequireAuth } from '@/routes/RequireAuth';

function NotFound() {
  return (
    <EmptyState
      icon={Compass}
      title="Page not found"
      description="The page you were looking for does not exist."
      action={
        <Link to="/">
          <Button variant="secondary">Back to overview</Button>
        </Link>
      }
    />
  );
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/sign-in" element={<SignIn />} />
      <Route
        element={
          <RequireAuth>
            <AppShell />
          </RequireAuth>
        }
      >
        <Route index element={<Overview />} />
        <Route path="endpoints" element={<Endpoints />} />
        <Route path="endpoints/:endpointId" element={<EndpointDetail />} />
        <Route path="incidents" element={<Incidents />} />
        <Route path="sla" element={<SlaPolicies />} />
        <Route path="alerts" element={<AlertRules />} />
        <Route path="settings" element={<Settings />} />
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  );
}
