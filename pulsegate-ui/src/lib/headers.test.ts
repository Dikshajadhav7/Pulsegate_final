import { describe, expect, it } from 'vitest';
import { formatHeaders, parseHeaders } from '@/lib/headers';

describe('parseHeaders', () => {
  it('reads one header per line and keeps colons inside values', () => {
    expect(parseHeaders('Accept: application/json\n\nX-Trace: a:b:c\n')).toEqual({
      headers: { Accept: 'application/json', 'X-Trace': 'a:b:c' },
      error: null,
    });
  });

  it('points at the line that is malformed', () => {
    expect(parseHeaders('Accept: */*\nnot a header').error).toBe('Line 2 must look like "Name: value"');
    expect(parseHeaders('Bad Name: x').error).toBe('"Bad Name" is not a valid header name');
  });

  it('round-trips through formatHeaders', () => {
    const headers = { Authorization: 'Bearer abc', 'X-Env': 'prod' };
    expect(parseHeaders(formatHeaders(headers)).headers).toEqual(headers);
  });
});
