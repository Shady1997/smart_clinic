import { afterEach, describe, expect, it, vi } from 'vitest';
import { api, http } from '@/services/api';
import { saveFile } from '@/services/saveFile';

afterEach(() => vi.restoreAllMocks());

describe('api() envelope unwrapping', () => {
  it('returns null (not undefined) when the server omits data — e.g. a new patient without a profile', async () => {
    vi.spyOn(http, 'request').mockResolvedValue({ data: { success: true, meta: { requestId: 'r1' } } });
    await expect(api({ url: '/me/patient-profile' })).resolves.toBeNull();
  });
  it('returns the data when present', async () => {
    vi.spyOn(http, 'request').mockResolvedValue({ data: { success: true, data: { patientId: 'p1' } } });
    await expect(api<{ patientId: string }>({ url: '/x' })).resolves.toEqual({ patientId: 'p1' });
  });
});

describe('saveFile', () => {
  function stubUrls() {
    const create = vi.fn<(b: Blob) => string>(() => 'blob:test');
    Object.assign(URL, { createObjectURL: create, revokeObjectURL: vi.fn() });
    return create;
  }
  function setTouch(touch: boolean) {
    // jsdom has no matchMedia: provide one that reports a touch screen (phone) or a mouse (desktop).
    Object.defineProperty(window, 'matchMedia', {
      configurable: true, writable: true,
      value: vi.fn((q: string) => ({ matches: touch && q.includes('coarse') } as MediaQueryList)),
    });
  }

  it('desktop: downloads through a hidden link as a binary file (so the browser saves instead of displaying it)', async () => {
    const create = stubUrls(); setTouch(false);
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    await saveFile(new Blob(['{"a":1}'], { type: 'application/json' }), 'my-data.json');
    expect(click).toHaveBeenCalledOnce();
    expect(create.mock.calls[0][0].type).toBe('application/octet-stream');
    expect(document.querySelector('a[download]')).toBeNull(); // link cleaned up
  });

  it('phone with file sharing: opens the share sheet instead of navigating to the blob', async () => {
    stubUrls(); setTouch(true);
    const share = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { canShare: () => true, share });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    await saveFile(new Blob(['{}']), 'my-data.json');
    expect(share).toHaveBeenCalledOnce();
    expect((share.mock.calls[0][0] as { files: File[] }).files[0].type).toBe('application/json');
    expect(click).not.toHaveBeenCalled();
  });

  it('phone where sharing is refused: falls back to the download link', async () => {
    stubUrls(); setTouch(true);
    Object.assign(navigator, { canShare: () => true, share: vi.fn().mockRejectedValue(new DOMException('no', 'NotAllowedError')) });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    await saveFile(new Blob(['{}']), 'my-data.json');
    expect(click).toHaveBeenCalledOnce();
  });

  it('phone where the user closes the share sheet: does nothing else', async () => {
    stubUrls(); setTouch(true);
    Object.assign(navigator, { canShare: () => true, share: vi.fn().mockRejectedValue(new DOMException('x', 'AbortError')) });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    await saveFile(new Blob(['{}']), 'my-data.json');
    expect(click).not.toHaveBeenCalled();
  });
});
