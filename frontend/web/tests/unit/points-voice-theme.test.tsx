import { describe, expect, it, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { pointsQuote } from '@/modules/loyalty/loyaltyApi';
import { applyToSchedule, isScheduleChange } from '@/modules/voice/voiceApply';
import { ThemeModeProvider, ThemeModeToggle, useThemeMode } from '@/theme/ThemeMode';
import type { DoctorSchedule, LoyaltyProgram } from '@/types/api';

const program: LoyaltyProgram = {
  enabled: true, pointsPerVisit: 10, amountPerPointMinor: 1000, pointValueMinor: 100,
  minRedeemPoints: 50, maxDiscountPercent: 50, expiryMonths: 12, onlineRedemption: true,
};

describe('points discount (same rules as the server)', () => {
  it('gives one point = its value, up to the most the clinic allows', () => {
    expect(pointsQuote(program, 1000, 1000, 30000)).toEqual({ points: 150, discountMinor: 15000 });
    expect(pointsQuote(program, 80, 80, 30000)).toEqual({ points: 80, discountMinor: 8000 });
  });
  it('gives nothing below the smallest number of points, or when the program is off', () => {
    expect(pointsQuote(program, 40, 40, 30000)).toEqual({ points: 0, discountMinor: 0 });
    expect(pointsQuote({ ...program, enabled: false }, 500, 500, 30000)).toEqual({ points: 0, discountMinor: 0 });
    expect(pointsQuote(undefined, 500, 500, 30000)).toEqual({ points: 0, discountMinor: 0 });
  });
});

describe('voice assistant changes', () => {
  const schedule: DoctorSchedule = {
    doctorId: 'd', slotMinutes: 15, allowPatientBooking: true, bookingWindowDays: 30, minNoticeMinutes: 60,
    consultationFeeMinor: 0, requirePrepayment: false, refundCutoffHours: 24, onlineDiscountPercent: 0,
    weekly: [{ day: 'FRIDAY', start: '10:00', end: '14:00' }, { day: 'MONDAY', start: '09:00', end: '12:00' }], timeOff: [],
  };
  it('replaces hours on the days spoken, removes days off and adds a vacation', () => {
    const next = applyToSchedule(schedule, [
      { kind: 'SET_HOURS', days: ['SATURDAY', 'MONDAY'], start: '17:00', end: '22:00' },
      { kind: 'DAYS_OFF', days: ['FRIDAY'] },
      { kind: 'TIME_OFF', from: '2026-12-20', to: '2026-12-25' },
      { kind: 'SLOT_MINUTES', minutes: 20 },
      { kind: 'FEE', amountMajor: 300 },
      { kind: 'ONLINE_DISCOUNT', percent: 10 },
    ], 'EGP');
    expect(next.weekly).toEqual([
      { day: 'SATURDAY', start: '17:00', end: '22:00' }, { day: 'MONDAY', start: '17:00', end: '22:00' },
    ]);
    expect(next.timeOff).toHaveLength(1);
    expect(next.slotMinutes).toBe(20);
    expect(next.consultationFeeMinor).toBe(30000);
    expect(next.onlineDiscountPercent).toBe(10);
    expect(schedule.weekly).toHaveLength(2); // the original is untouched
  });
  it('treats inviting an assistant separately from schedule changes', () => {
    expect(isScheduleChange({ kind: 'INVITE', email: 'a@b.c', role: 'RECEPTIONIST' })).toBe(false);
    expect(isScheduleChange({ kind: 'FEE', amountMajor: 1 })).toBe(true);
  });
});

function Mode() { const { mode } = useThemeMode(); return <span data-testid="mode">{mode}</span>; }

describe('light and dark mode', () => {
  beforeEach(() => localStorage.clear());
  it('switches to dark and remembers the choice', async () => {
    render(<ThemeModeProvider><ThemeModeToggle /><Mode /></ThemeModeProvider>);
    await userEvent.click(screen.getByRole('button'));
    await userEvent.click(await screen.findByRole('menuitem', { name: /dark|داكن/i }));
    expect(screen.getByTestId('mode').textContent).toBe('dark');
    expect(localStorage.getItem('sc.themeMode')).toBe('dark');
  });
});
