import { useMutation } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { authApi } from '@/api/auth';
import { ApiError } from '@/api/client';
import { Button } from '@/components/common/Button';
import { Field, Input } from '@/components/common/Field';
import { useAuth } from '@/lib/auth';

type Mode = 'sign-in' | 'register';

export function SignIn() {
  const { isAuthenticated, signIn } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [mode, setMode] = useState<Mode>('sign-in');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  const from = (location.state as { from?: string } | null)?.from ?? '/';

  const submit = useMutation({
    mutationFn: async () => {
      if (mode === 'register') {
        await authApi.register(email, password);
      }
      await signIn(email, password);
    },
    onSuccess: () => navigate(from, { replace: true }),
  });

  if (isAuthenticated) {
    return <Navigate to={from} replace />;
  }

  const onSubmit = (event: FormEvent) => {
    event.preventDefault();
    submit.mutate();
  };

  const error = submit.error instanceof ApiError ? submit.error : null;
  const formError = error && error.fieldErrors.length === 0 ? error.message : null;

  return (
    <div className="flex min-h-screen items-center justify-center px-4">
      <div className="w-full max-w-sm animate-fade-in">
        <div className="mb-8 flex items-center gap-2.5">
          <svg viewBox="0 0 32 32" className="h-7 w-7" aria-hidden>
            <rect width="32" height="32" rx="8" fill="#18181b" />
            <path d="M5 17h6l3-8 4 14 3-6h6" fill="none" stroke="#10b981" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
          <span className="text-base font-semibold tracking-tight text-fg">PulseGate</span>
        </div>
        <h1 className="text-xl tracking-tight">{mode === 'sign-in' ? 'Sign in' : 'Create an account'}</h1>
        <p className="mt-1 text-sm text-fg-muted">
          {mode === 'sign-in' ? 'Monitor your APIs and their SLAs.' : 'Start monitoring in a couple of minutes.'}
        </p>

        <form onSubmit={onSubmit} className="mt-8 space-y-4" noValidate>
          <Field label="Email" error={error?.fieldMessage('email')}>
            {(id, describedBy) => (
              <Input id={id} type="email" autoComplete="email" required aria-describedby={describedBy} invalid={Boolean(error?.fieldMessage('email'))}
                value={email} onChange={(event) => setEmail(event.target.value)} autoFocus />
            )}
          </Field>
          <Field label="Password" hint={mode === 'register' ? 'At least 12 characters.' : undefined} error={error?.fieldMessage('password')}>
            {(id, describedBy) => (
              <Input id={id} type="password" autoComplete={mode === 'register' ? 'new-password' : 'current-password'} required
                aria-describedby={describedBy} invalid={Boolean(error?.fieldMessage('password'))}
                value={password} onChange={(event) => setPassword(event.target.value)} />
            )}
          </Field>
          {formError && (
            <p role="alert" className="rounded-md border border-down/30 bg-down/10 px-3 py-2 text-xs text-down">
              {formError}
            </p>
          )}
          <Button type="submit" className="w-full" disabled={submit.isPending || !email || !password}>
            {submit.isPending ? 'Please wait' : mode === 'sign-in' ? 'Sign in' : 'Create account'}
          </Button>
        </form>

        <p className="mt-6 text-center text-xs text-fg-muted">
          {mode === 'sign-in' ? 'New to PulseGate?' : 'Already have an account?'}{' '}
          <button
            type="button"
            className="font-medium text-interactive hover:underline"
            onClick={() => {
              setMode(mode === 'sign-in' ? 'register' : 'sign-in');
              submit.reset();
            }}
          >
            {mode === 'sign-in' ? 'Create an account' : 'Sign in'}
          </button>
        </p>
      </div>
    </div>
  );
}
