import { describe, expect, it } from 'vitest';
import { formatDate, formatDateTime } from '../../src/components/format';
import { daysLeft } from '../../src/modules/billing/billingApi';
import { lt } from '../../src/modules/specialty/templatesApi';

describe('date formatting', () => {
  it('shows a dash for missing values and keeps unparseable text', () => {
    expect(formatDate(undefined, 'en')).toBe('—');
    expect(formatDateTime(undefined, 'ar')).toBe('—');
    expect(formatDate('not a date', 'en')).toBe('not a date');
  });

  it('formats in English and Arabic', () => {
    expect(formatDate('2026-12-03T10:00:00Z', 'en')).toContain('2026');
    expect(formatDate('2026-12-03T10:00:00Z', 'ar')).toMatch(/[٠-٩]/);
  });
});

describe('billing days left', () => {
  it('rounds up and never goes negative', () => {
    expect(daysLeft(undefined)).toBe(0);
    expect(daysLeft(new Date(Date.now() - 86_400_000).toISOString())).toBe(0);
    expect(daysLeft(new Date(Date.now() + 3.5 * 86_400_000).toISOString())).toBe(4);
  });
});

describe('bilingual text helper', () => {
  it('prefers the UI language and falls back to the other one', () => {
    expect(lt({ en: 'Pain', ar: 'الألم' }, 'ar')).toBe('الألم');
    expect(lt({ en: 'Pain', ar: '' }, 'ar')).toBe('Pain');
    expect(lt({ en: '', ar: 'الألم' }, 'en')).toBe('الألم');
    expect(lt(undefined, 'en')).toBe('');
  });
});
