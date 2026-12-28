import { describe, expect, it } from 'vitest';
import { CONDITION_ORDER, CONDITIONS, conditionLabel } from '@/lib/conditions';

describe('conditionLabel', () => {
  it('matches the labels the alert engine stores on incidents', () => {
    expect(conditionLabel('LATENCY', 1000)).toBe('LATENCY>1000');
    expect(conditionLabel('HTTP_500', 0)).toBe('HTTP_500');
    expect(conditionLabel('BURN_RATE', 0)).toBe('BURN_RATE');
    expect(conditionLabel('BURN_RATE', 6)).toBe('BURN_RATE>=6');
  });
});

describe('CONDITIONS', () => {
  it('offers every condition exactly once', () => {
    expect(new Set(CONDITION_ORDER).size).toBe(Object.keys(CONDITIONS).length);
  });

  it('only latency requires a threshold', () => {
    expect(CONDITION_ORDER.filter((condition) => CONDITIONS[condition].threshold?.required)).toEqual(['LATENCY']);
  });
});
