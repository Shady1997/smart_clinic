/** Locale-aware formatting. Arabic UI uses Arabic-Indic digits only where the locale says so. */
export function formatDate(value: string | undefined, lang: string) {
  if (!value) return '—';
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { dateStyle: 'medium' }).format(d);
}

export function formatDateTime(value: string | undefined, lang: string) {
  if (!value) return '—';
  return new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { dateStyle: 'medium', timeStyle: 'short' })
    .format(new Date(value));
}
