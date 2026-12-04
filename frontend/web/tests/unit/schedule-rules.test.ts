import { describe, expect, it } from 'vitest';
import { blockProblems } from '@/modules/appointments/scheduleRules';

const b = (day: string, start: string, end: string) => ({ day, start, end }) as never;

describe('working-hours checks shown next to each row', () => {
  it('accepts evening hours and hours until midnight (12:00 AM)', () => {
    expect(blockProblems([b('SUNDAY', '18:00', '22:00'), b('MONDAY', '18:00', '00:00')]).size).toBe(0);
  });
  it('flags an end before the start, e.g. 10 PM → 2 AM', () => {
    expect(blockProblems([b('SUNDAY', '22:00', '02:00')]).get(0)).toBe('endBeforeStart');
  });
  it('flags overlapping periods on the same day only', () => {
    const p = blockProblems([b('SUNDAY', '09:00', '13:00'), b('SUNDAY', '12:00', '15:00'), b('MONDAY', '12:00', '15:00')]);
    expect(p.get(0)).toBe('overlap'); expect(p.get(1)).toBe('overlap'); expect(p.has(2)).toBe(false);
  });
  it('flags a cleared time', () => {
    expect(blockProblems([b('SUNDAY', '', '13:00')]).get(0)).toBe('incomplete');
  });
});
