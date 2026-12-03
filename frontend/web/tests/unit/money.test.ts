import { describe, expect, it } from 'vitest';
import { currencyDigits, formatMoney, toMajor, toMinor } from '../../src/modules/payments/money';

describe('money helpers (integer minor units)', () => {
  it('uses each currency’s own precision', () => {
    expect(currencyDigits('EGP')).toBe(2);
    expect(currencyDigits('KWD')).toBe(3);
    expect(currencyDigits('JOD')).toBe(3);
  });

  it('formats minor units for display', () => {
    expect(formatMoney(30050, 'EGP', 'en')).toContain('300.50');
    expect(formatMoney(1500, 'KWD', 'en')).toContain('1.500');
    expect(formatMoney(228000, 'EGP', 'en')).toContain('2,280.00');
  });

  it('formats with Arabic-Indic digits in Arabic', () => {
    expect(formatMoney(30050, 'EGP', 'ar')).toMatch(/[٠-٩]/);
  });

  it('converts typed amounts to minor units and rejects invalid input', () => {
    expect(toMinor('300.50', 'EGP')).toBe(30050);
    expect(toMinor('300,5', 'EGP')).toBe(30050);
    expect(toMinor('1.234', 'KWD')).toBe(1234);
    expect(toMinor('0.1', 'EGP')).toBe(10);           // no floating-point drift
    expect(toMinor('-1', 'EGP')).toBeNaN();
    expect(toMinor('abc', 'EGP')).toBeNaN();
    expect(toMajor(1500, 'KWD')).toBe('1.500');
    expect(toMajor(30050, 'EGP')).toBe('300.50');
  });
});
