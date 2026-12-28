import { describe, expect, it } from 'vitest';
import { formatDuration, formatFrequency, formatLatency, formatPercent, formatRelative } from '@/lib/format';
import { isExpired, tokenExpiry } from '@/lib/token';

describe('formatLatency', () => {
  it('rounds milliseconds and switches to seconds for slow responses', () => {
    expect(formatLatency(142.6)).toBe('143ms');
    expect(formatLatency(12_340)).toBe('12.3s');
    expect(formatLatency(null)).toBe('--');
  });
});

describe('formatPercent', () => {
  it('keeps two decimals by default because 99.9 and 99.95 differ in SLA terms', () => {
    expect(formatPercent(99.954)).toBe('99.95%');
    expect(formatPercent(undefined)).toBe('--');
  });
});

describe('formatRelative', () => {
  const now = Date.parse('2026-03-01T12:00:00Z');

  it('describes recent and past instants', () => {
    expect(formatRelative('2026-03-01T11:59:50Z', now)).toBe('just now');
    expect(formatRelative('2026-03-01T11:55:00Z', now)).toBe('5 minutes ago');
    expect(formatRelative('2026-03-01T09:00:00Z', now)).toBe('3 hours ago');
    expect(formatRelative(null, now)).toBe('never');
  });
});

describe('formatDuration', () => {
  it('uses the two most significant units', () => {
    expect(formatDuration('2026-03-01T12:00:00Z', '2026-03-01T12:00:42Z')).toBe('42s');
    expect(formatDuration('2026-03-01T12:00:00Z', '2026-03-01T14:15:00Z')).toBe('2h 15m');
    expect(formatDuration('2026-03-01T12:00:00Z', '2026-03-03T13:00:00Z')).toBe('2d 1h');
  });
});

describe('formatFrequency', () => {
  it('reads like a schedule', () => {
    expect(formatFrequency(5)).toBe('every 5m');
    expect(formatFrequency(120)).toBe('every 2h');
    expect(formatFrequency(1440)).toBe('daily');
  });
});

describe('token expiry', () => {
  const encode = (claims: object) => `header.${btoa(JSON.stringify(claims)).replace(/=+$/, '')}.signature`;

  it('reads exp from the payload', () => {
    expect(tokenExpiry(encode({ exp: 1_700_000_000 }))).toBe(1_700_000_000_000);
    expect(tokenExpiry('not-a-jwt')).toBeNull();
  });

  it('treats a token about to lapse as expired', () => {
    const token = encode({ exp: 1_000 });
    expect(isExpired(token, 995_000)).toBe(true);
    expect(isExpired(token, 900_000)).toBe(false);
  });
});
