// End-to-end check of a running stack: drives the public API through the
// gateway and asserts on what each service should have done, including the
// email in MailHog.
//
//   PROBE_ALLOW_PRIVATE_TARGETS=true docker compose -f docker/docker-compose.yml up -d --build
//   node scripts/e2e.mjs
//
// Private targets must be allowed because the scenario probes containers on
// the Compose network: a closed port stands in for an outage and MailHog's
// web UI for a healthy service.

const GATEWAY = process.env.GATEWAY_URL ?? 'http://localhost:8080';
const MAILHOG = process.env.MAILHOG_URL ?? 'http://localhost:8025';
const DOWN_URL = 'http://redis:6390/health';
const HEALTHY_URL = 'http://mailhog:8025/';

let token = null;
let failures = 0;

async function call(method, path, { body, headers = {}, expect = [200, 201, 204] } = {}) {
  const response = await fetch(GATEWAY + path, {
    method,
    headers: {
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
      ...headers,
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await response.text();
  const data = text ? JSON.parse(text) : null;
  if (!expect.includes(response.status)) {
    throw new Error(`${method} ${path} answered ${response.status}: ${text}`);
  }
  return { status: response.status, data };
}

async function waitFor(description, probe, timeoutMs = 60_000) {
  const deadline = Date.now() + timeoutMs;
  let last;
  while (Date.now() < deadline) {
    last = await probe();
    if (last) return last;
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
  throw new Error(`Timed out waiting for ${description}`);
}

function check(description, condition, detail = '') {
  if (condition) {
    console.log(`  ok    ${description}`);
  } else {
    failures += 1;
    console.log(`  FAIL  ${description}${detail ? `: ${detail}` : ''}`);
  }
}

async function step(title, action) {
  console.log(`\n${title}`);
  return action();
}

async function mailFor(email, matches) {
  const response = await fetch(`${MAILHOG}/api/v2/messages?limit=100`);
  const { items } = await response.json();
  return items.find((item) => item.Raw.To.includes(email) && matches(item.Content.Headers.Subject?.[0] ?? ''));
}

async function main() {
  const email = `e2e-${Date.now()}@pulsegate.test`;
  const password = 'correct-horse-battery';

  await step('Account and workspace', async () => {
    const registered = await call('POST', '/api/auth/register', { body: { email, password } });
    check('registration returns 201', registered.status === 201);
    token = (await call('POST', '/api/auth/login', { body: { email, password } })).data.accessToken;
    check('login issues a token', typeof token === 'string' && token.split('.').length === 3);
    const unauthenticated = await fetch(`${GATEWAY}/api/workspaces`);
    check('the gateway rejects requests without a credential', unauthenticated.status === 401);
  });

  const workspaceId = await step('Workspace', async () => {
    const id = (await call('POST', '/api/workspaces', { body: { name: 'E2E' } })).data.workspaceId;
    token = (await call('POST', '/api/auth/token')).data.accessToken;
    const members = (await call('GET', `/api/workspaces/${id}/members`)).data;
    check('the creator is the owner', members.length === 1 && members[0].role === 'OWNER');
    return id;
  });

  const endpointBody = (name, url) => ({ name, url, method: 'GET', frequencyMinutes: 1, expectedStatus: 200 });

  const { database, checkout } = await step('Endpoints, dependency and rules', async () => {
    const databaseId = (await call('POST', '/api/endpoints', { body: { workspaceId, ...endpointBody('Database', DOWN_URL) } })).data.endpointId;
    const checkoutId = (await call('POST', '/api/endpoints', { body: { workspaceId, ...endpointBody('Checkout', DOWN_URL) } })).data.endpointId;
    await call('PUT', `/api/dependencies/${checkoutId}`, { body: { workspaceId, dependsOn: [databaseId] } });
    const cycle = await call('PUT', `/api/dependencies/${databaseId}`, { body: { workspaceId, dependsOn: [checkoutId] }, expect: [400] });
    check('a dependency cycle is rejected', cycle.status === 400);
    for (const endpointId of [databaseId, checkoutId]) {
      await call('POST', '/api/alerts/rules', {
        body: { workspaceId, endpointId, condition: 'DOWN', threshold: 0, consecutiveChecks: 1, severity: 'CRITICAL' },
      });
    }
    const rules = (await call('GET', `/api/alerts/rules?workspaceId=${workspaceId}`)).data;
    check('both rules are stored', rules.length === 2);
    const dryRun = (await call('POST', '/api/alerts/rules/test', {
      body: { condition: 'LATENCY', threshold: 500, sample: { status: 'UP', httpCode: 200, latencyMs: 900 } },
    })).data;
    check('the rule tester evaluates without saving', dryRun.breached === true);
    return { database: databaseId, checkout: checkoutId };
  });

  const incidents = () => call('GET', `/api/incidents?workspaceId=${workspaceId}`).then((response) => response.data);

  const rootIncident = await step('Upstream outage', async () => {
    const result = (await call('POST', `/api/endpoints/${database}/probe`)).data;
    check('the probe reports DOWN', result.status === 'DOWN', JSON.stringify(result));
    const incident = await waitFor('an incident on the database', async () =>
      (await incidents()).find((candidate) => candidate.endpointId === database && candidate.status === 'OPEN'));
    check('the incident is critical and alerted', incident.severity === 'CRITICAL' && incident.alerted && incident.suppressedByIncidentId === null);
    const results = await waitFor('stored probe results', async () => {
      const stored = (await call('GET', `/api/analytics/results?endpointId=${database}`)).data;
      return stored.length > 0 ? stored : null;
    });
    check('analytics stored the result from Kafka', results[0].status === 'DOWN');
    return incident;
  });

  await step('Email notification', async () => {
    const message = await waitFor('the alert email', () =>
      mailFor(email, (subject) => subject.includes(`CRITICAL: DOWN on endpoint ${database}`)));
    check('an alert email reached the workspace member', Boolean(message), message.Content.Headers.Subject[0]);
    const timeline = (await call('GET', `/api/incidents/${rootIncident.id}`)).data.timeline;
    check('the timeline records the notification', timeline.some((entry) => entry.type === 'NOTIFIED'));
  });

  await step('Cascading suppression', async () => {
    await call('POST', `/api/endpoints/${checkout}/probe`);
    const incident = await waitFor('an incident on checkout', async () =>
      (await incidents()).find((candidate) => candidate.endpointId === checkout && candidate.status === 'OPEN'));
    check('the downstream incident is suppressed by the root cause',
      incident.suppressedByIncidentId === rootIncident.id && !incident.alerted, JSON.stringify(incident));
    await new Promise((resolve) => setTimeout(resolve, 3000));
    const mail = await mailFor(email, (subject) => subject.includes(`on endpoint ${checkout}`));
    check('no email was sent for the suppressed incident', !mail);
  });

  await step('SLA burn rate', async () => {
    const burnRule = (await call('POST', '/api/alerts/rules', {
      body: { workspaceId, endpointId: database, condition: 'BURN_RATE', threshold: 0, severity: 'HIGH' },
    })).data.ruleId;
    const policyId = (await call('POST', '/api/sla/policies', {
      body: { workspaceId, endpointId: database, errorBudgetPercent: 0.1, periodHours: 720 },
    })).data.policyId;

    // The calculator ignores windows with fewer than five checks, where one
    // failure would swing the rate to an extreme; build up a real signal.
    for (let attempt = 0; attempt < 5; attempt += 1) {
      await call('POST', `/api/endpoints/${database}/probe`);
    }
    const status = await waitFor('enough failing checks to breach', async () => {
      const current = (await call('GET', `/api/sla/burnrate?policyId=${policyId}`)).data;
      return current.thresholdExceeded ? current : null;
    });
    check('a fully failing endpoint burns budget at the maximum rate', status.currentBurnRate >= 999, JSON.stringify(status));
    check('the policy reports its threshold as exceeded', status.thresholdExceeded === true);
    check('the budget is overspent', status.remainingBudget < 0);

    // The scheduled job publishes to sla.burnrate once a minute.
    const incident = await waitFor('a burn-rate incident from the scheduled job', async () =>
      (await incidents()).find((candidate) => candidate.ruleId === burnRule && candidate.status === 'OPEN'), 120_000);
    check('the burn-rate rule opened an incident', incident.condition === 'BURN_RATE', JSON.stringify(incident));
  });

  await step('Recovery', async () => {
    await call('PUT', `/api/endpoints/${database}`, { body: endpointBody('Database', HEALTHY_URL) });
    const result = (await call('POST', `/api/endpoints/${database}/probe`)).data;
    check('the probe reports UP', result.status === 'UP', JSON.stringify(result));
    const resolved = await waitFor('the root incident to resolve', async () => {
      const incident = (await call('GET', `/api/incidents/${rootIncident.id}`)).data.incident;
      return incident.status === 'RESOLVED' ? incident : null;
    });
    check('the incident resolved as recovered', resolved.resolution === 'RECOVERED');
    const resolvedMail = await waitFor('the resolution email', () =>
      mailFor(email, (subject) => subject.startsWith('[PulseGate] Resolved') && subject.includes(`endpoint ${database}`)));
    check('a resolution email was sent', Boolean(resolvedMail));
  });

  await step('Chain probe', async () => {
    // MailHog's API stands in for a service whose second call needs a value
    // from the first.
    const flow = (await call('POST', '/api/endpoints', {
      body: { workspaceId, ...endpointBody('Mail API flow', 'http://mailhog:8025/api/v2/messages?limit=1'), extractor: 'pageSize=$.count' },
    })).data.endpointId;
    await call('POST', `/api/endpoints/${flow}/chain`, {
      body: [{ stepOrder: 1, url: 'http://mailhog:8025/api/v2/messages?limit={{pageSize}}', method: 'GET', expectedStatus: 200 }],
    });
    await call('POST', `/api/endpoints/${flow}/probe`);
    const runs = await waitFor('a stored chain result', async () => {
      const stored = (await call('GET', `/api/analytics/chains?endpointId=${flow}`)).data;
      return stored.length > 0 ? stored : null;
    });
    check('the chain passed using the extracted value', runs[0].overallStatus === 'PASS', JSON.stringify(runs[0]));
  });

  await step('API keys', async () => {
    const created = (await call('POST', `/api/workspaces/${workspaceId}/keys`, { body: { name: 'ci', expiresInDays: 30 } })).data;
    const saved = token;
    token = null;
    const listed = await call('GET', `/api/endpoints?workspaceId=${workspaceId}`, { headers: { 'X-Api-Key': created.rawKey } });
    check('an API key can read monitoring data', listed.data.length === 3);
    const denied = await call('POST', `/api/workspaces/${workspaceId}/keys`, {
      headers: { 'X-Api-Key': created.rawKey }, body: { name: 'escalation' }, expect: [401, 403],
    });
    check('an API key cannot mint more keys', denied.status === 403 || denied.status === 401);
    token = saved;
  });

  console.log(failures === 0 ? '\nAll checks passed.' : `\n${failures} check(s) failed.`);
  process.exitCode = failures === 0 ? 0 : 1;
}

main().catch((error) => {
  console.error(`\n${error.message}`);
  process.exitCode = 1;
});
