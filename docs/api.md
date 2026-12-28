# PulseGate API reference

All requests go through the gateway (`http://localhost:8080` locally). Bodies
are JSON. Timestamps are ISO-8601 instants in UTC.

## Authentication

Two credentials are accepted:

| Credential | Header | Can call |
|---|---|---|
| User access token (RS256 JWT, 1 hour) | `Authorization: Bearer <token>` | everything |
| Workspace API key | `X-Api-Key: <key>` | everything except `/api/auth/**` and `/api/workspaces/**` |

The gateway validates tokens locally against the auth service's JWK set and
forwards the caller as trusted headers. Clients cannot set those headers
themselves; the gateway strips them from incoming requests.

Requests are rate limited per API key, or per user for tokens, with a token
bucket (20 requests per second sustained, bursts of 40). Over the limit the
gateway answers `429`.

## Errors

Every service returns the same error shape:

```json
{
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/alerts/rules",
  "timestamp": "2026-03-02T10:15:30Z",
  "fieldErrors": [
    { "field": "threshold", "message": "must be greater than or equal to 0" }
  ]
}
```

| Status | Meaning |
|---|---|
| 400 | Validation failed, or the body is not valid JSON |
| 401 | Missing, expired or invalid credential |
| 403 | The `workspaceId` in the request is not one the caller belongs to |
| 404 | The resource does not exist, or belongs to another workspace |
| 409 | The request conflicts with the current state, for example resolving a resolved incident |
| 429 | Rate limit, or too many failed logins (10 per minute per account and per client address) |
| 503 | A dependency the request needs, such as Redis, is unavailable |

A resource in another workspace answers `404`, not `403`, so ids cannot be
probed for existence.

## Auth service

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/api/auth/register` | `{ email, password }` (password 12 to 128 characters) | `201 { userId }` |
| POST | `/api/auth/login` | `{ email, password }` | `{ accessToken, expiresIn }` |
| POST | `/api/auth/token` | none | a fresh token with current workspace memberships |
| GET | `/api/auth/me` | | `{ userId, email }` |
| POST | `/api/workspaces` | `{ name }` | `201 { workspaceId }` |
| GET | `/api/workspaces` | | `[{ id, name, role }]` |
| GET | `/api/workspaces/{id}/members` | | `[{ userId, email, role }]` |
| POST | `/api/workspaces/{id}/keys` | `{ name, expiresInDays? }` (1 to 365, omit for no expiry) | `201 { keyId, keyPrefix, rawKey, expiresAt }` |
| GET | `/api/workspaces/{id}/keys` | | `[{ id, name, keyPrefix, createdAt, expiresAt }]` |
| DELETE | `/api/workspaces/{id}/keys/{keyId}` | | `204` |

`rawKey` is returned once. Only its SHA-256 hash is stored.

Workspace membership is embedded in the token, so after creating a workspace
call `POST /api/auth/token` before using it.

## Probe engine

| Method | Path | Notes |
|---|---|---|
| POST | `/api/endpoints` | create; returns `201 { endpointId }` |
| GET | `/api/endpoints?workspaceId=` | list |
| GET | `/api/endpoints/{id}` | |
| PUT | `/api/endpoints/{id}` | replace configuration; reschedules the check |
| DELETE | `/api/endpoints/{id}` | unschedules and deletes, including its chain |
| POST | `/api/endpoints/{id}/probe` | run one check now and return the result |
| POST | `/api/endpoints/{id}/chain` | replace the chain steps |
| GET | `/api/endpoints/{id}/chain` | |

Endpoint body:

```json
{
  "workspaceId": 1,
  "name": "Checkout login",
  "url": "https://api.example.com/login",
  "method": "POST",
  "frequencyMinutes": 1,
  "headers": { "Content-Type": "application/json" },
  "expectedStatus": 200,
  "extractor": "token=$.accessToken; requestId=header:X-Request-Id"
}
```

`frequencyMinutes` is 1 to 1440. Private, loopback and link-local targets are
rejected unless `PROBE_ALLOW_PRIVATE_TARGETS=true`.

A chain hangs off an endpoint: the endpoint's own check runs first, then each
step in `stepOrder`. An extractor is a list of `name=expression` rules, where
the expression is a JSONPath or `header:Name`. The variables it produces can
be used as `{{name}}` in the URL and headers of later steps. Later values
override earlier ones of the same name. The chain stops at the first failing
step, because every later step depends on it.

```json
[
  { "stepOrder": 1, "url": "https://api.example.com/orders?limit=1",
    "headers": { "Authorization": "Bearer {{token}}" },
    "extractor": "orderId=$.items[0].id", "expectedStatus": 200 },
  { "stepOrder": 2, "url": "https://api.example.com/orders/{{orderId}}", "expectedStatus": 200 }
]
```

## Analytics service

| Method | Path | Query |
|---|---|---|
| GET | `/api/analytics/results` | `endpointId`, `from?`, `to?` |
| GET | `/api/analytics/trends` | `endpointId`, `period` (default `24h`; any of `15m`, `24h`, `7d` up to `90d`); uptime, p50, p95, p99 |
| GET | `/api/analytics/series` | `endpointId`, `period`, `bucket?`; checks, failures and latency per bucket |
| GET | `/api/analytics/summary` | `workspaceId`; latest status and sparkline per endpoint |
| GET | `/api/analytics/chains` | `endpointId`, `limit?` |
| POST | `/api/sla/policies` | body `{ workspaceId, endpointId, errorBudgetPercent, periodHours }` |
| GET | `/api/sla/policies?workspaceId=` | |
| DELETE | `/api/sla/policies/{id}` | |
| GET | `/api/sla/burnrate?policyId=` | current burn rate, short-window rate, threshold, remaining budget |
| GET | `/api/sla/burnrate/history` | `policyId`, `period?` (default `24h`, retained for 7 days) |

`errorBudgetPercent` is the allowed failure share: `0.1` is a 99.9 % objective.
`periodHours` is 1 to 2160 (90 days).

Burn rate uses two windows: one hour and five minutes. A policy is in breach
only when both exceed the threshold. That avoids paging on a single bad
minute and clears quickly after recovery. The threshold is the rate that would spend 2 %
of the budget in one hour, which for a 30-day period is 14.4.

## Alert engine

| Method | Path | Body or query |
|---|---|---|
| POST | `/api/alerts/rules` | `{ workspaceId, endpointId, condition, threshold, consecutiveChecks?, severity?, active? }` |
| GET | `/api/alerts/rules?workspaceId=` | |
| GET | `/api/alerts/rules/{id}` | |
| PUT | `/api/alerts/rules/{id}` | as POST, without `workspaceId` |
| DELETE | `/api/alerts/rules/{id}` | resolves any open incident for the rule |
| POST | `/api/alerts/rules/test` | `{ condition, threshold, sample }`; evaluates without saving |
| GET | `/api/incidents` | `workspaceId`, `status?` (`OPEN`, `RESOLVED`), `limit?` |
| GET | `/api/incidents/{id}` | incident with its timeline |
| PATCH | `/api/incidents/{id}/resolve` | manual resolution |
| GET | `/api/dependencies?workspaceId=` | the workspace dependency graph |
| PUT | `/api/dependencies/{endpointId}` | `{ workspaceId, dependsOn: [ids] }` |
| DELETE | `/api/dependencies/{endpointId}?workspaceId=` | |

Conditions:

| Condition | Source | Threshold |
|---|---|---|
| `DOWN` | probe result | none |
| `HTTP_500` | probe result | none |
| `HTTP_4XX` | probe result | none |
| `LATENCY` | probe result | milliseconds, required |
| `CHAIN_FAILURE` | chain result | none |
| `BURN_RATE` | burn-rate event | minimum rate; 0 uses the policy's own verdict |

`consecutiveChecks` (1 to 20, default 1) is how many breaching observations in a
row open an incident. One healthy observation resolves it. `severity` is
`CRITICAL`, `HIGH` (default), `MEDIUM` or `LOW`.

Dependencies drive cascading suppression. If an endpoint fails while one of its
upstreams, directly or transitively, already has an open incident, the new
incident is recorded as suppressed and links to the root cause; no email is
sent. A cycle is rejected with `400`.

## Kafka topics

| Topic | Producer | Key | Payload |
|---|---|---|---|
| `probe.results` | probe-engine | endpointId | `endpointId, workspaceId, timestamp, status, httpCode, latencyMs, responseSize` |
| `chain.results` | probe-engine | endpointId | `chainId, endpointId, workspaceId, timestamp, overallStatus, steps[{ stepOrder, url, status, latencyMs }]` |
| `sla.burnrate` | analytics-service | endpointId | `policyId, endpointId, workspaceId, computedAt, burnRate, thresholdExceeded, errorBudgetPercent, periodHours` |
| `alert.fired` | alert-engine | endpointId | `incidentId, ruleId, endpointId, workspaceId, severity, condition, firedAt` |
| `alert.resolved` | alert-engine | endpointId | `incidentId, resolvedAt` |
| `notification.delivery_failed` | alert-engine | incidentId | `incidentId, channel, reason, failedAt, attempts` |

Keying by endpoint keeps every event for one endpoint on one partition, in
order. Consumers are idempotent. Probe and chain results are deduplicated by
`(endpointId, timestamp)`. Rule state only advances for events newer than the
last one it saw.

## Actuator

Each service exposes `/actuator/health/liveness`, `/actuator/health/readiness`
and `/actuator/prometheus` on its own port. The gateway also answers
`/actuator/health` for load balancers.
