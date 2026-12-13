import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { labFlag } from '@/modules/lab/labCatalog';
import { weekStartFor } from '@/modules/appointments/WeekCalendar';
import { BarChart, Donut } from '@/components/charts';

describe('lab values', () => {
  it('flags values against the range, reading Arabic digits and decimal commas', () => {
    expect(labFlag({ name: 'HbA1c', value: '7.8', refLow: 4, refHigh: 5.6 })).toBe('HIGH');
    expect(labFlag({ name: 'Glucose', value: '٩٥', refLow: 70, refHigh: 99 })).toBe('NORMAL');
    expect(labFlag({ name: 'Hb', value: '10,5', refLow: 12, refHigh: 17 })).toBe('LOW');
    expect(labFlag({ name: 'HDL', value: '35', refLow: 40 })).toBe('LOW');
    expect(labFlag({ name: 'Note', value: 'positive' , refHigh: 1 })).toBeUndefined();
    expect(labFlag({ name: 'X', value: '5' })).toBeUndefined();
  });
});

describe('week calendar', () => {
  it('starts the week on the region’s first day (Saturday in Egypt)', () => {
    expect(weekStartFor('2026-12-13', 'EG')).toBe('2026-12-12'); // Sunday → Saturday
    expect(weekStartFor('2026-12-12', 'EG')).toBe('2026-12-12');
    expect(weekStartFor('2026-12-18', 'EG')).toBe('2026-12-12'); // Friday → previous Saturday
  });
});

describe('charts', () => {
  it('draw with an accessible name and a legend', () => {
    render(<BarChart ariaLabel="Income" labels={['1', '2']} series={[{ key: 'a', label: 'Desk', color: '#00f', values: [1, 2] }, { key: 'b', label: 'Online', color: '#0f0', values: [0, 3] }]} />);
    expect(screen.getByRole('img', { name: 'Income' })).toBeTruthy();
    expect(screen.getByText('Online')).toBeTruthy();
    render(<Donut ariaLabel="Today" center="4" items={[{ key: 'x', label: 'Seen', value: 3, color: '#0a0' }]} />);
    expect(screen.getByText('Seen')).toBeTruthy();
  });
});
