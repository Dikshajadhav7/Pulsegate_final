import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Copy, KeyRound, Plus, Trash2 } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '@/api/client';
import { workspacesApi } from '@/api/workspaces';
import { Button } from '@/components/common/Button';
import { Card, CardHeader } from '@/components/common/Card';
import { Dialog } from '@/components/common/Dialog';
import { Field, Input, Select } from '@/components/common/Field';
import { PageHeader } from '@/components/common/PageHeader';
import { SkeletonRows } from '@/components/common/SkeletonCard';
import { EmptyState, ErrorState } from '@/components/common/States';
import { Badge } from '@/components/common/StatusBadge';
import { Table, Td, Th, Tr } from '@/components/common/Table';
import { useAuth } from '@/lib/auth';
import { formatDateTime } from '@/lib/format';
import { useWorkspace, useWorkspaceId } from '@/lib/workspace';
import type { CreatedApiKey } from '@/types/api';

const EXPIRY_OPTIONS: { label: string; days: number | null }[] = [
  { label: '30 days', days: 30 },
  { label: '90 days', days: 90 },
  { label: '1 year', days: 365 },
  { label: 'Never', days: null },
];

export function Settings() {
  return (
    <>
      <PageHeader title="Settings" description="Workspaces, members and API keys." />
      <div className="space-y-6">
        <WorkspacesCard />
        <MembersCard />
        <ApiKeysCard />
        <Card className="p-5">
          <CardHeader
            title="Endpoint configuration"
            description="Check intervals, timeouts, expected status codes and chain steps are set per endpoint."
            action={<Link to="/endpoints"><Button variant="secondary" size="sm">Manage endpoints</Button></Link>}
          />
        </Card>
      </div>
    </>
  );
}

function WorkspacesCard() {
  const { workspaces, current, select } = useWorkspace();
  const { refresh } = useAuth();
  const queryClient = useQueryClient();
  const [name, setName] = useState('');

  // Workspace membership travels in the access token, so the token has to be
  // reissued before the gateway lets requests into the new workspace.
  const create = useMutation({
    mutationFn: async (workspaceName: string) => {
      const created = await workspacesApi.create(workspaceName);
      await refresh();
      await queryClient.invalidateQueries({ queryKey: ['workspaces'] });
      return created.workspaceId;
    },
    onSuccess: (workspaceId) => {
      setName('');
      select(workspaceId);
    },
  });
  const error = create.error instanceof ApiError ? create.error : null;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (name.trim()) create.mutate(name.trim());
  };

  return (
    <Card className="p-5">
      <CardHeader title="Workspaces" description="Endpoints, rules and incidents belong to exactly one workspace." />
      <ul className="mt-4 divide-y divide-line/60">
        {workspaces.map((workspace) => (
          <li key={workspace.id} className="flex items-center justify-between py-2.5 text-sm">
            <div className="flex items-center gap-3">
              <span className="text-fg">{workspace.name}</span>
              <span className="font-mono text-xs text-fg-muted">#{workspace.id}</span>
              <Badge tone="neutral">{workspace.role.toLowerCase()}</Badge>
            </div>
            {workspace.id === current?.id ? (
              <span className="text-xs text-healthy">Current</span>
            ) : (
              <Button variant="ghost" size="sm" onClick={() => select(workspace.id)}>Switch</Button>
            )}
          </li>
        ))}
      </ul>
      <form onSubmit={submit} className="mt-4 flex items-start gap-2" noValidate>
        <div className="max-w-xs flex-1">
          <Field label="New workspace" error={error?.fieldMessage('name') ?? (error && error.fieldErrors.length === 0 ? error.message : undefined)}>
            {(id, describedBy) => (
              <Input id={id} aria-describedby={describedBy} placeholder="Payments team" maxLength={100} value={name} onChange={(event) => setName(event.target.value)} />
            )}
          </Field>
        </div>
        <Button type="submit" variant="secondary" className="mt-6" disabled={create.isPending || !name.trim()}>
          {create.isPending ? 'Creating' : 'Create'}
        </Button>
      </form>
    </Card>
  );
}

function MembersCard() {
  const workspaceId = useWorkspaceId();
  const members = useQuery({ queryKey: ['members', workspaceId], queryFn: () => workspacesApi.members(workspaceId) });

  return (
    <Card className="overflow-hidden">
      <div className="p-5 pb-3">
        <CardHeader title="Members" description="Everyone listed here receives incident emails for this workspace." />
      </div>
      {members.isError ? (
        <ErrorState error={members.error} onRetry={() => void members.refetch()} />
      ) : members.isLoading ? (
        <SkeletonRows rows={2} columns={2} />
      ) : (
        <Table>
          <thead>
            <tr><Th>Email</Th><Th>Role</Th></tr>
          </thead>
          <tbody>
            {members.data?.map((member) => (
              <Tr key={member.userId}>
                <Td className="text-fg">{member.email}</Td>
                <Td><Badge tone="neutral">{member.role.toLowerCase()}</Badge></Td>
              </Tr>
            ))}
          </tbody>
        </Table>
      )}
    </Card>
  );
}

function ApiKeysCard() {
  const workspaceId = useWorkspaceId();
  const queryClient = useQueryClient();
  const keys = useQuery({ queryKey: ['api-keys', workspaceId], queryFn: () => workspacesApi.keys(workspaceId) });
  const [creating, setCreating] = useState(false);
  const [revealed, setRevealed] = useState<CreatedApiKey | null>(null);

  const remove = useMutation({
    mutationFn: (keyId: number) => workspacesApi.deleteKey(workspaceId, keyId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['api-keys', workspaceId] }),
  });

  return (
    <Card className="overflow-hidden">
      <div className="p-5 pb-3">
        <CardHeader
          title="API keys"
          description="For CI pipelines and scripts. Send the key in the X-API-Key header; it is rate limited per key."
          action={<Button size="sm" onClick={() => setCreating(true)}><Plus className="h-3.5 w-3.5" /> New key</Button>}
        />
      </div>
      {keys.isError ? (
        <ErrorState error={keys.error} onRetry={() => void keys.refetch()} />
      ) : keys.isLoading ? (
        <SkeletonRows rows={2} columns={4} />
      ) : (keys.data?.length ?? 0) === 0 ? (
        <EmptyState icon={KeyRound} title="No API keys" description="Keys are only shown once, when they are created." />
      ) : (
        <Table>
          <thead>
            <tr><Th>Name</Th><Th>Prefix</Th><Th>Created</Th><Th>Expires</Th><Th><span className="sr-only">Actions</span></Th></tr>
          </thead>
          <tbody>
            {keys.data?.map((key) => (
              <Tr key={key.id}>
                <Td className="text-fg">{key.name}</Td>
                <Td className="font-mono text-xs text-fg-secondary">{key.keyPrefix}</Td>
                <Td className="text-fg-secondary">{formatDateTime(key.createdAt)}</Td>
                <Td className="text-fg-secondary">{key.expiresAt ? formatDateTime(key.expiresAt) : 'Never'}</Td>
                <Td align="right">
                  <Button variant="ghost" size="sm" onClick={() => remove.mutate(key.id)} aria-label={`Revoke ${key.name}`}>
                    <Trash2 className="h-3.5 w-3.5" />
                  </Button>
                </Td>
              </Tr>
            ))}
          </tbody>
        </Table>
      )}
      <CreateKeyDialog
        open={creating}
        workspaceId={workspaceId}
        onClose={() => setCreating(false)}
        onCreated={(created) => {
          setCreating(false);
          setRevealed(created);
        }}
      />
      <RevealKeyDialog created={revealed} onClose={() => setRevealed(null)} />
    </Card>
  );
}

function CreateKeyDialog({ open, workspaceId, onClose, onCreated }: {
  open: boolean;
  workspaceId: number;
  onClose: () => void;
  onCreated: (created: CreatedApiKey) => void;
}) {
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [expiry, setExpiry] = useState(1);

  const create = useMutation({
    mutationFn: () => workspacesApi.createKey(workspaceId, name.trim(), EXPIRY_OPTIONS[expiry]?.days ?? null),
    onSuccess: async (created) => {
      await queryClient.invalidateQueries({ queryKey: ['api-keys', workspaceId] });
      setName('');
      onCreated(created);
    },
  });
  const error = create.error instanceof ApiError ? create.error : null;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };

  return (
    <Dialog
      open={open}
      onClose={onClose}
      title="New API key"
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" form="key-form" disabled={create.isPending || !name.trim()}>{create.isPending ? 'Creating' : 'Create key'}</Button>
        </>
      }
    >
      <form id="key-form" onSubmit={submit} className="space-y-4" noValidate>
        <Field label="Name" error={error?.fieldMessage('name')}>
          {(id, describedBy) => <Input id={id} aria-describedby={describedBy} placeholder="deploy-pipeline" maxLength={100} value={name} onChange={(event) => setName(event.target.value)} />}
        </Field>
        <Field label="Expires after" error={error?.fieldMessage('expiresInDays')}>
          {(id) => (
            <Select id={id} value={expiry} onChange={(event) => setExpiry(Number(event.target.value))}>
              {EXPIRY_OPTIONS.map((option, index) => <option key={option.label} value={index}>{option.label}</option>)}
            </Select>
          )}
        </Field>
        {error && error.fieldErrors.length === 0 && <p role="alert" className="text-xs text-down">{error.message}</p>}
      </form>
    </Dialog>
  );
}

function RevealKeyDialog({ created, onClose }: { created: CreatedApiKey | null; onClose: () => void }) {
  const [copied, setCopied] = useState(false);

  const copy = async () => {
    if (!created) return;
    await navigator.clipboard.writeText(created.rawKey);
    setCopied(true);
  };

  return (
    <Dialog
      open={created !== null}
      onClose={() => {
        setCopied(false);
        onClose();
      }}
      title="Copy your API key"
      description="This is the only time the full key is shown. Only a hash is stored, so a lost key cannot be recovered, only replaced."
      footer={<Button onClick={() => { setCopied(false); onClose(); }}>Done</Button>}
    >
      <div className="flex items-center gap-2 rounded-md border border-line bg-base p-3">
        <code className="min-w-0 flex-1 break-all font-mono text-xs text-fg">{created?.rawKey}</code>
        <Button variant="secondary" size="sm" onClick={() => void copy()}>
          <Copy className="h-3.5 w-3.5" /> {copied ? 'Copied' : 'Copy'}
        </Button>
      </div>
    </Dialog>
  );
}
