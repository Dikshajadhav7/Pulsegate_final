import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useEffect, useState, type FormEvent } from 'react';
import { ApiError } from '@/api/client';
import { endpointsApi } from '@/api/endpoints';
import { Button } from '@/components/common/Button';
import { Dialog } from '@/components/common/Dialog';
import { Field, Input, Select } from '@/components/common/Field';
import { formatFrequency } from '@/lib/format';
import { formatHeaders, parseHeaders } from '@/lib/headers';
import type { Endpoint } from '@/types/api';

/** Mirrors the probe engine's schedule: every value divides an hour or a day evenly. */
const FREQUENCIES = [1, 2, 5, 10, 15, 30, 60, 120, 360, 720, 1440];
const METHODS = ['GET', 'HEAD', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS'];

interface EndpointFormProps {
  open: boolean;
  workspaceId: number;
  endpoint?: Endpoint;
  onClose: () => void;
  onSaved?: (endpointId: number) => void;
}

interface FormState {
  name: string;
  url: string;
  method: string;
  frequencyMinutes: number;
  expectedStatus: string;
  headers: string;
  extractor: string;
}

function initialState(endpoint?: Endpoint): FormState {
  return {
    name: endpoint?.name ?? '',
    url: endpoint?.url ?? 'https://',
    method: endpoint?.method ?? 'GET',
    frequencyMinutes: endpoint?.frequencyMinutes ?? 5,
    expectedStatus: String(endpoint?.expectedStatus ?? 200),
    headers: formatHeaders(endpoint?.headers),
    extractor: endpoint?.extractor ?? '',
  };
}

export function EndpointForm({ open, workspaceId, endpoint, onClose, onSaved }: EndpointFormProps) {
  const queryClient = useQueryClient();
  const [form, setForm] = useState<FormState>(() => initialState(endpoint));
  const [headerError, setHeaderError] = useState<string | null>(null);

  // Reset on open, or when a different endpoint is passed; keyed on the id so
  // a background refetch of the same endpoint does not wipe the user's edits.
  const endpointId = endpoint?.id;
  useEffect(() => {
    if (open) {
      setForm(initialState(endpoint));
      setHeaderError(null);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, endpointId]);

  const save = useMutation({
    mutationFn: async () => {
      const parsed = parseHeaders(form.headers);
      if (parsed.error) {
        setHeaderError(parsed.error);
        throw new ApiError(400, parsed.error);
      }
      const input = {
        name: form.name.trim(),
        url: form.url.trim(),
        method: form.method,
        frequencyMinutes: form.frequencyMinutes,
        expectedStatus: Number(form.expectedStatus),
        headers: parsed.headers,
        extractor: form.extractor.trim() || null,
      };
      if (endpoint) {
        await endpointsApi.update(endpoint.id, input);
        return endpoint.id;
      }
      return (await endpointsApi.create(workspaceId, input)).endpointId;
    },
    onSuccess: async (endpointId) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['endpoints', workspaceId] }),
        queryClient.invalidateQueries({ queryKey: ['endpoint', endpointId] }),
      ]);
      onSaved?.(endpointId);
      onClose();
    },
  });

  const update = <K extends keyof FormState>(key: K, value: FormState[K]) => setForm((current) => ({ ...current, [key]: value }));
  const error = save.error instanceof ApiError ? save.error : null;
  const fieldError = (field: string) => error?.fieldMessage(field);
  const generalError = error && error.fieldErrors.length === 0 && !headerError ? error.message : null;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setHeaderError(null);
    save.mutate();
  };

  return (
    <Dialog
      open={open}
      onClose={onClose}
      width="lg"
      title={endpoint ? 'Edit endpoint' : 'Add endpoint'}
      description="Checks run from the probe engine on the schedule below; redirects are not followed."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" form="endpoint-form" disabled={save.isPending}>
            {save.isPending ? 'Saving' : endpoint ? 'Save changes' : 'Add endpoint'}
          </Button>
        </>
      }
    >
      <form id="endpoint-form" onSubmit={submit} className="grid grid-cols-6 gap-4" noValidate>
        <div className="col-span-6">
          <Field label="Name" error={fieldError('name')}>
            {(id, describedBy) => (
              <Input id={id} aria-describedby={describedBy} invalid={Boolean(fieldError('name'))} value={form.name}
                onChange={(event) => update('name', event.target.value)} placeholder="Checkout API" />
            )}
          </Field>
        </div>
        <div className="col-span-2">
          <Field label="Method" error={fieldError('method')}>
            {(id) => (
              <Select id={id} value={form.method} onChange={(event) => update('method', event.target.value)}>
                {METHODS.map((method) => (
                  <option key={method}>{method}</option>
                ))}
              </Select>
            )}
          </Field>
        </div>
        <div className="col-span-4">
          <Field label="URL" error={fieldError('url')}>
            {(id, describedBy) => (
              <Input id={id} aria-describedby={describedBy} invalid={Boolean(fieldError('url'))} className="font-mono" value={form.url}
                onChange={(event) => update('url', event.target.value)} placeholder="https://api.example.com/health" />
            )}
          </Field>
        </div>
        <div className="col-span-3">
          <Field label="Check frequency" error={fieldError('frequencyMinutes')}>
            {(id) => (
              <Select id={id} value={form.frequencyMinutes} onChange={(event) => update('frequencyMinutes', Number(event.target.value))}>
                {FREQUENCIES.map((minutes) => (
                  <option key={minutes} value={minutes}>
                    {formatFrequency(minutes)}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        </div>
        <div className="col-span-3">
          <Field label="Expected status" error={fieldError('expectedStatus')}>
            {(id, describedBy) => (
              <Input id={id} aria-describedby={describedBy} type="number" min={100} max={599} className="font-mono" value={form.expectedStatus}
                onChange={(event) => update('expectedStatus', event.target.value)} />
            )}
          </Field>
        </div>
        <div className="col-span-6">
          <Field label="Request headers" hint="One per line, as Name: value" error={headerError ?? fieldError('headers')}>
            {(id, describedBy) => (
              <textarea id={id} aria-describedby={describedBy} rows={3} spellCheck={false} value={form.headers}
                onChange={(event) => update('headers', event.target.value)} placeholder="Authorization: Bearer ..."
                className="block w-full rounded-md border border-line bg-base px-3 py-2 font-mono text-xs text-fg placeholder:text-fg-muted transition-colors duration-hover hover:border-line-strong focus:border-interactive focus:outline-none" />
            )}
          </Field>
        </div>
        <div className="col-span-6">
          <Field label="Extractor" hint={'Values for chain steps, e.g. token=$.data.token; session=header:X-Session'} error={fieldError('extractor')}>
            {(id, describedBy) => (
              <Input id={id} aria-describedby={describedBy} className="font-mono" value={form.extractor}
                onChange={(event) => update('extractor', event.target.value)} placeholder="Optional" />
            )}
          </Field>
        </div>
        {generalError && (
          <p role="alert" className="col-span-6 rounded-md border border-down/30 bg-down/10 px-3 py-2 text-xs text-down">
            {generalError}
          </p>
        )}
      </form>
    </Dialog>
  );
}
