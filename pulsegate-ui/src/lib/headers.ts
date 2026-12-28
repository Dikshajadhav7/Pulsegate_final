/**
 * Request headers are edited as text, one "Name: value" per line, which is
 * how people already copy them out of curl and browser dev tools.
 */
export function parseHeaders(text: string): { headers: Record<string, string>; error: string | null } {
  const headers: Record<string, string> = {};
  const lines = text.split('\n').map((line) => line.trim()).filter(Boolean);
  for (const [index, line] of lines.entries()) {
    const separator = line.indexOf(':');
    if (separator <= 0) {
      return { headers: {}, error: `Line ${index + 1} must look like "Name: value"` };
    }
    const name = line.slice(0, separator).trim();
    if (!/^[!#$%&'*+.^_`|~0-9A-Za-z-]+$/.test(name)) {
      return { headers: {}, error: `"${name}" is not a valid header name` };
    }
    headers[name] = line.slice(separator + 1).trim();
  }
  if (Object.keys(headers).length > 32) {
    return { headers: {}, error: 'At most 32 headers' };
  }
  return { headers, error: null };
}

export function formatHeaders(headers: Record<string, string> | null | undefined): string {
  return Object.entries(headers ?? {})
    .map(([name, value]) => `${name}: ${value}`)
    .join('\n');
}
