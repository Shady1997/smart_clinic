/**
 * Sends unexpected browser errors to the API, which forwards them (scrubbed) to GlitchTip when
 * ERROR_TRACKING_DSN is set on the server. Off: nothing is sent. Never sends page content or form values:
 * only the error type, message, stack and the page path (no query string).
 */
const MAX_PER_PAGE = 10;
let sent = 0;
let enabled: boolean | null = null;
const seen = new Set<string>();

export function clientErrorPayload(err: unknown, path: string) {
  const e = err instanceof Error ? err : new Error(typeof err === 'string' ? err : 'Non-error thrown');
  return {
    type: e.name || 'Error',
    message: (e.message || '').slice(0, 500),
    stack: (e.stack || '').split('\n').slice(0, 30).join('\n'),
    path: path.split('?')[0],
    release: import.meta.env.VITE_APP_RELEASE ?? undefined,
    userAgent: navigator.userAgent,
  };
}

async function isEnabled(): Promise<boolean> {
  if (enabled !== null) return enabled;
  try {
    const r = await fetch('/api/v1/public/client-errors/enabled');
    enabled = r.ok && (await r.json())?.data === true;
  } catch {
    enabled = false;
  }
  return enabled;
}

export async function reportClientError(err: unknown) {
  if (sent >= MAX_PER_PAGE) return;
  const payload = clientErrorPayload(err, window.location.pathname);
  const key = `${payload.type}:${payload.message}`;
  if (seen.has(key)) return;
  seen.add(key);
  if (!(await isEnabled())) return;
  sent += 1;
  try {
    await fetch('/api/v1/public/client-errors', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload), keepalive: true });
  } catch {
    /* reporting must never cause another error */
  }
}

export function installErrorReporting() {
  window.addEventListener('error', (e) => { if (e.error) void reportClientError(e.error); });
  window.addEventListener('unhandledrejection', (e) => {
    const r = e.reason;
    // Failed API calls are already handled and shown on screen; only report real code errors.
    if (r && typeof r === 'object' && ('isAxiosError' in r || 'code' in r && 'status' in r)) return;
    void reportClientError(r);
  });
}
