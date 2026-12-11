import type { TFunction } from 'i18next';
import type { DoctorSchedule, VoiceCommand, Weekday } from '@/types/api';
import { toMinor } from '@/modules/payments/money';

export const isScheduleChange = (c: VoiceCommand) => c.kind !== 'INVITE';

/** Applies the confirmed schedule changes to a copy of the doctor's schedule (the server checks it again when saving). */
export function applyToSchedule(s: DoctorSchedule, commands: VoiceCommand[], currency: string): DoctorSchedule {
  let weekly = [...s.weekly];
  const timeOff = [...s.timeOff];
  const next: DoctorSchedule = { ...s };
  for (const c of commands) {
    switch (c.kind) {
      case 'SET_HOURS': {
        const days = (c.days ?? []) as Weekday[];
        weekly = weekly.filter((b) => !days.includes(b.day)).concat(days.map((day) => ({ day, start: c.start!, end: c.end! })));
        break;
      }
      case 'DAYS_OFF':
        weekly = weekly.filter((b) => !(c.days ?? []).includes(b.day));
        break;
      case 'TIME_OFF':
        if (c.from && c.to) timeOff.push({ from: c.from, to: c.to, reason: 'Vacation' });
        break;
      case 'SLOT_MINUTES': next.slotMinutes = c.minutes!; break;
      case 'FEE': next.consultationFeeMinor = toMinor(String(c.amountMajor ?? 0), currency); break;
      case 'ONLINE_DISCOUNT': next.onlineDiscountPercent = c.percent!; break;
      case 'ONLINE_BOOKING': next.allowPatientBooking = !!c.on; break;
      default: break;
    }
  }
  const order: Weekday[] = ['SATURDAY', 'SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'];
  weekly.sort((a, b) => order.indexOf(a.day) - order.indexOf(b.day) || a.start.localeCompare(b.start));
  return { ...next, weekly, timeOff };
}

/** One readable line per change, in the user's language. */
export function describe(c: VoiceCommand, t: TFunction, lang: string): string {
  const days = (c.days ?? []).map((d) => t(`schedule.day.${d}`)).join(lang === 'ar' ? '، ' : ', ');
  switch (c.kind) {
    case 'SET_HOURS': return t('voice.do.hours', { days, start: c.start, end: c.end === '00:00' ? '24:00' : c.end });
    case 'DAYS_OFF': return t('voice.do.daysOff', { days });
    case 'TIME_OFF': return t('voice.do.timeOff', { from: c.from, to: c.to });
    case 'SLOT_MINUTES': return t('voice.do.slot', { minutes: c.minutes });
    case 'FEE': return t('voice.do.fee', { amount: c.amountMajor });
    case 'ONLINE_DISCOUNT': return t('voice.do.discount', { percent: c.percent });
    case 'ONLINE_BOOKING': return t(c.on ? 'voice.do.bookingOn' : 'voice.do.bookingOff');
    case 'INVITE': return t('voice.do.invite', { email: c.email, role: t(`roles.${c.role}`) });
    default: return c.kind;
  }
}
