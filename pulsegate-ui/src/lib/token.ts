/**
 * Reads the expiry from a JWT without verifying it. The gateway does the
 * verifying; the console only needs to know when to stop sending a token it
 * already knows has lapsed.
 */
export function tokenExpiry(token: string): number | null {
  const payload = token.split('.')[1];
  if (!payload) {
    return null;
  }
  try {
    const json = atob(payload.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(payload.length / 4) * 4, '='));
    const claims = JSON.parse(json) as { exp?: unknown };
    return typeof claims.exp === 'number' ? claims.exp * 1000 : null;
  } catch {
    return null;
  }
}

export function isExpired(token: string, now: number = Date.now(), skewMs = 10_000): boolean {
  const expiry = tokenExpiry(token);
  return expiry !== null && expiry - skewMs <= now;
}
