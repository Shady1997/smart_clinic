import { describe, expect, it } from 'vitest';
import { invoiceTotals, lineTotals } from '@/modules/invoicing/invoiceMath';
import { completeness, tagColor } from '@/modules/patients/PatientTagsBar';
import { answerText } from '@/modules/intake/intakeApi';
import type { PatientView } from '@/types/api';

describe('invoice arithmetic (same as the server)', () => {
  it('charges VAT after the discount, rounded half-up', () => {
    expect(lineTotals(333, 1, 0, 14)).toMatchObject({ tax: 47, total: 380 });
    expect(lineTotals(1000, 1, 5000, 14).total).toBe(0);
    const t = invoiceTotals([
      { unitPriceMinor: 40000, quantity: 1, discountMinor: 0, taxRatePercent: 0 },
      { unitPriceMinor: 10000, quantity: 2, discountMinor: 5000, taxRatePercent: 14 },
    ]);
    expect(t).toEqual({ subtotal: 60000, discount: 5000, tax: 2100, total: 57100 });
  });
});

describe('patient labels and completeness', () => {
  it('gives a label the same colour every time', () => {
    expect(tagColor('Diabetic')).toBe(tagColor('Diabetic'));
  });
  it('counts the details reception should collect', () => {
    const p = { demographics: { fullName: 'A', phone: '0100' }, gender: 'FEMALE', dateOfBirth: '2000-01-01' } as unknown as PatientView;
    expect(completeness(p)).toBe(43);
  });
});

describe('intake answers', () => {
  it('shows yes/no, lists and empty answers', () => {
    const f = { key: 'k', label: 'K', type: 'YES_NO' as const, required: false, options: [] };
    expect(answerText(f, true, 'Yes', 'No')).toBe('Yes');
    expect(answerText(f, ['a', 'b'], 'Yes', 'No')).toBe('a، b');
    expect(answerText(f, undefined, 'Yes', 'No')).toBe('—');
  });
});
