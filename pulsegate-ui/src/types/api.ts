// Wire types for the gateway's REST API. Timestamps are ISO-8601 strings;
// ids are numbers because every id fits comfortably in 2^53.

export type ProbeStatus = 'UP' | 'DEGRADED' | 'DOWN';
export type WorkspaceRole = 'OWNER' | 'ADMIN' | 'MEMBER';
export type Severity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';
export type AlertCondition = 'DOWN' | 'HTTP_500' | 'HTTP_4XX' | 'LATENCY' | 'CHAIN_FAILURE' | 'BURN_RATE';
export type IncidentStatus = 'OPEN' | 'RESOLVED';
export type IncidentResolution = 'RECOVERED' | 'MANUAL' | 'RULE_CHANGED' | 'RULE_REMOVED';

export interface FieldError {
  field: string;
  message: string;
}

export interface ErrorBody {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  fieldErrors?: FieldError[];
}

export interface Token {
  accessToken: string;
  expiresIn: number;
}

export interface CurrentUser {
  userId: number;
  email: string;
}

export interface Workspace {
  id: number;
  name: string;
  role: WorkspaceRole;
}

export interface WorkspaceMember {
  userId: number;
  email: string;
  role: WorkspaceRole;
}

export interface ApiKey {
  id: number;
  name: string;
  keyPrefix: string;
  createdAt: string;
  expiresAt: string | null;
}

export interface CreatedApiKey {
  keyId: number;
  keyPrefix: string;
  rawKey: string;
  expiresAt: string | null;
}

export interface Endpoint {
  id: number;
  workspaceId: number;
  name: string;
  url: string;
  method: string;
  frequencyMinutes: number;
  headers: Record<string, string>;
  expectedStatus: number;
  extractor: string | null;
  createdAt: string;
  nextRunAt: string | null;
}

export interface EndpointInput {
  name: string;
  url: string;
  method: string;
  frequencyMinutes: number;
  expectedStatus: number;
  headers: Record<string, string>;
  extractor: string | null;
}

export interface ChainStep {
  id: number;
  stepOrder: number;
  url: string;
  method: string;
  extractor: string | null;
  headers: Record<string, string>;
  expectedStatus: number;
}

export interface ManualProbeResult {
  status: ProbeStatus;
  latencyMs: number | null;
  httpCode: number | null;
  timestamp: string;
  failureReason: string | null;
}

export interface ProbeResult {
  endpointId: number;
  timestamp: string;
  status: ProbeStatus;
  httpCode: number | null;
  latencyMs: number | null;
  responseSize: number | null;
}

export interface Trends {
  endpointId: number;
  period: string;
  avgLatency: number | null;
  p50: number | null;
  p95: number | null;
  p99: number | null;
  uptimePercent: number | null;
  totalChecks: number;
}

export interface SeriesPoint {
  timestamp: string;
  checks: number;
  failures: number;
  avgLatency: number | null;
  p95: number | null;
}

export interface SparkPoint {
  timestamp: string;
  avgLatency: number | null;
}

export interface EndpointSummary {
  endpointId: number;
  lastStatus: ProbeStatus | null;
  lastLatencyMs: number | null;
  lastCheckedAt: string | null;
  uptimePercent: number | null;
  avgLatency: number | null;
  totalChecks: number;
  sparkline: SparkPoint[];
}

export interface ChainStepResult {
  stepOrder: number;
  url: string;
  status: number | null;
  latencyMs: number | null;
}

export interface ChainResult {
  chainId: number;
  endpointId: number;
  timestamp: string;
  overallStatus: ProbeStatus;
  steps: ChainStepResult[];
}

export interface SlaPolicy {
  policyId: number;
  workspaceId: number;
  endpointId: number;
  errorBudgetPercent: number;
  periodHours: number;
  createdAt: string;
}

export interface BurnRateStatus {
  policyId: number;
  endpointId: number;
  currentBurnRate: number | null;
  shortWindowBurnRate: number | null;
  threshold: number;
  thresholdExceeded: boolean;
  remainingBudget: number | null;
  computedAt: string;
}

export interface AlertRule {
  id: number;
  workspaceId: number;
  endpointId: number;
  condition: AlertCondition;
  conditionLabel: string;
  threshold: number;
  consecutiveChecks: number;
  severity: Severity;
  active: boolean;
  createdAt: string;
}

export interface AlertRuleInput {
  endpointId: number;
  condition: AlertCondition;
  threshold: number;
  consecutiveChecks: number;
  severity: Severity;
  active: boolean;
}

export interface RuleTestResult {
  conditionLabel: string;
  breached: boolean;
  reason: string | null;
}

export interface Incident {
  id: number;
  workspaceId: number;
  endpointId: number;
  ruleId: number;
  severity: Severity;
  condition: string;
  status: IncidentStatus;
  startedAt: string;
  resolvedAt: string | null;
  description: string | null;
  resolution: IncidentResolution | null;
  resolvedByUserId: number | null;
  suppressedByIncidentId: number | null;
  alerted: boolean;
}

export type TimelineType = 'OPENED' | 'SUPPRESSED' | 'UNSUPPRESSED' | 'NOTIFIED' | 'NOTIFICATION_FAILED' | 'RESOLVED';

export interface TimelineEntry {
  occurredAt: string;
  type: TimelineType;
  detail: string | null;
}

export interface IncidentDetail {
  incident: Incident;
  timeline: TimelineEntry[];
}
