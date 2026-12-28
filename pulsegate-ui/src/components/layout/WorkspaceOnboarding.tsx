import { useMutation } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { ApiError } from '@/api/client';
import { workspacesApi } from '@/api/workspaces';
import { Button } from '@/components/common/Button';
import { Card } from '@/components/common/Card';
import { Field, Input } from '@/components/common/Field';
import { useAuth } from '@/lib/auth';
import { useWorkspace } from '@/lib/workspace';

/** Shown to an account that belongs to no workspace yet; everything else is scoped to one. */
export function WorkspaceOnboarding() {
  const { refresh } = useAuth();
  const { select } = useWorkspace();
  const [name, setName] = useState('');

  const create = useMutation({
    mutationFn: async () => {
      const { workspaceId } = await workspacesApi.create(name.trim());
      // The new workspace is only usable once it is in the token.
      await refresh();
      return workspaceId;
    },
    onSuccess: select,
  });

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (name.trim()) create.mutate();
  };

  const error = create.error instanceof ApiError ? create.error : null;
  return (
    <div className="mx-auto mt-16 max-w-md">
      <Card className="p-6">
        <h1 className="text-lg">Create your first workspace</h1>
        <p className="mt-1 text-sm text-fg-muted">Endpoints, alert rules and SLA policies all live inside a workspace.</p>
        <form onSubmit={submit} className="mt-6 space-y-4">
          <Field label="Workspace name" error={error?.fieldMessage('name') ?? (error ? error.message : undefined)}>
            {(id, describedBy) => (
              <Input id={id} aria-describedby={describedBy} value={name} onChange={(event) => setName(event.target.value)} placeholder="Platform team" autoFocus />
            )}
          </Field>
          <Button type="submit" className="w-full" disabled={!name.trim() || create.isPending}>
            {create.isPending ? 'Creating' : 'Create workspace'}
          </Button>
        </form>
      </Card>
    </div>
  );
}
