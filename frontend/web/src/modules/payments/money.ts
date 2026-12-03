/** Formats integer minor units with the currency's own precision (EGP 2, KWD 3). */
export function formatMoney(minor: number, currency: string, lang: string, digits?: number) {
  const fmt = new Intl.NumberFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { style: 'currency', currency });
  const d = digits ?? fmt.resolvedOptions().maximumFractionDigits ?? 2;
  return fmt.format(minor / 10 ** d);
}

export function currencyDigits(currency: string) {
  return new Intl.NumberFormat('en', { style: 'currency', currency }).resolvedOptions().maximumFractionDigits ?? 2;
}

/** "300.50" → 30050 for EGP. Returns NaN for invalid input. */
export function toMinor(major: string, currency: string) {
  const n = Number(major.replace(',', '.'));
  if (!Number.isFinite(n) || n < 0) return NaN;
  return Math.round(n * 10 ** currencyDigits(currency));
}

export function toMajor(minor: number, currency: string) {
  const d = currencyDigits(currency);
  return (minor / 10 ** d).toFixed(d);
}
