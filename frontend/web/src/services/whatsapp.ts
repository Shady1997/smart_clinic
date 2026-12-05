/** Country dialing codes (same list as the server's PhoneNumbers.java). */
const DIAL: Record<string, string> = {
  EG: '20', SA: '966', AE: '971', KW: '965', QA: '974', BH: '973', OM: '968', JO: '962', LB: '961', MA: '212',
  TN: '216', DZ: '213', IQ: '964', LY: '218', SD: '249', PS: '970', SY: '963', YE: '967',
};

/** "0100 123 4567" (Egypt) → "201001234567". Accepts Arabic-Indic digits. Returns null if it can't tell. */
export function internationalDigits(phone: string | undefined | null, countryCode = 'EG'): string | null {
  if (!phone) return null;
  const ascii = phone.trim()
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06F0));
  const plus = ascii.startsWith('+');
  const digits = ascii.replace(/\D/g, '');
  if (!digits) return null;
  let out: string;
  if (plus) out = digits;
  else if (digits.startsWith('00')) out = digits.slice(2);
  else if (digits.startsWith('0')) {
    const dial = DIAL[countryCode.toUpperCase()];
    if (!dial) return null;
    out = dial + digits.slice(1);
  } else out = digits;
  return out.length >= 8 && out.length <= 15 ? out : null;
}

/** A link that opens WhatsApp (app or web) with the message typed in, ready to send. No API or account needed. */
export function waLink(phone: string | undefined | null, text?: string, countryCode = 'EG'): string | null {
  const to = internationalDigits(phone, countryCode);
  if (!to) return null;
  return `https://wa.me/${to}${text ? `?text=${encodeURIComponent(text)}` : ''}`;
}
