import { describe, expect, it } from 'vitest';
import { clientErrorPayload } from '@/services/errorReporting';

describe('browser error reports', () => {
  it('keeps the error and the page path, never the query string', () => {
    const p = clientErrorPayload(new TypeError('x is undefined'), '/patients/123?phone=0100');
    expect(p.type).toBe('TypeError');
    expect(p.message).toBe('x is undefined');
    expect(p.path).toBe('/patients/123');
  });
  it('turns non-errors into errors', () => {
    expect(clientErrorPayload('boom', '/').message).toBe('boom');
    expect(clientErrorPayload({ a: 1 }, '/').message).toBe('Non-error thrown');
  });
});
