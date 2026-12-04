import { describe, expect, it } from 'vitest';
import { z } from 'zod';
import { zodResolver } from '@hookform/resolvers/zod';
import i18n from '../../src/localization/i18n';

/** Guards the zod 4 + @hookform/resolvers 7 + i18next 27 upgrade at runtime (types alone don't prove it). */
describe('form validation after the upgrade', () => {
  const schema = z.object({
    email: z.email(),
    phone: z.string().regex(/^\+[1-9]\d{6,14}$/).optional().or(z.literal('')),
    password: z.string().min(10),
  });
  const resolve = (values: Record<string, unknown>) =>
    zodResolver(schema)(values as never, undefined, { fields: {}, shouldUseNativeValidation: false });

  it('accepts valid input, including an empty optional phone', async () => {
    const r = await resolve({ email: 'dr@clinic.eg', phone: '', password: 'long-enough-1' });
    expect(r.errors).toEqual({});
  });

  it('reports each invalid field', async () => {
    const r = await resolve({ email: 'not-an-email', phone: '0100', password: 'short' });
    expect(Object.keys(r.errors).sort()).toEqual(['email', 'password', 'phone']);
  });

  it('i18next interpolation and counts still work in both languages', async () => {
    await i18n.changeLanguage('en');
    expect(i18n.t('connect.expiresIn', { m: 4, s: '05' })).toBe('Expires in 4:05');
    await i18n.changeLanguage('ar');
    expect(i18n.t('connect.expiresIn', { m: 4, s: '05' })).toContain('4:05');
    expect(i18n.t('visits.amendedCount', { count: 2 })).toContain('2');
    await i18n.changeLanguage('en');
  });
});
