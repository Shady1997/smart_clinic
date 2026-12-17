import { describe, expect, it } from 'vitest';
import { isPageHidden } from '@/services/publicConfig';

const menu = ['/', '/lab', '/settings', '/settings/loyalty', '/inventory', '/security'];

describe('HIDDEN_PAGES', () => {
  it('hides listed menu pages and their sub-pages, in any spelling', () => {
    const hidden = ['LAB', '/settings/loyalty/'];
    expect(isPageHidden('/lab', hidden, menu)).toBe(true);
    expect(isPageHidden('/lab/orders/5', hidden, menu)).toBe(true);
    expect(isPageHidden('/settings/loyalty', hidden, menu)).toBe(true);
    expect(isPageHidden('/inventory', hidden, menu)).toBe(false);
  });

  it('hiding "settings" does not hide the other settings pages', () => {
    expect(isPageHidden('/settings', ['settings'], menu)).toBe(true);
    expect(isPageHidden('/settings/loyalty', ['settings'], menu)).toBe(false);
  });

  it('never hides the home page or Security', () => {
    expect(isPageHidden('/', ['', '/'], menu)).toBe(false);
    expect(isPageHidden('/security', ['security'], menu)).toBe(false);
  });

  it('shows everything when nothing is set', () => {
    expect(isPageHidden('/lab', undefined, menu)).toBe(false);
    expect(isPageHidden('/lab', [], menu)).toBe(false);
  });
});
