import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { ToothGlyph } from '@/modules/charting/DentalChartPanel';
import { GrowthChart } from '@/modules/charting/GrowthPanel';
import { TrendChart } from '@/modules/lab/LabTrendsPanel';
import type { CurvePoint, GrowthPoint, LabSeries } from '@/modules/charting/chartingApi';

const setTooth = vi.fn();
vi.mock('@/modules/charting/chartingApi', async (orig) => ({
  ...(await orig<typeof import('@/modules/charting/chartingApi')>()),
  chartingApi: {
    dental: vi.fn().mockResolvedValue({ dentition: 'PERMANENT', teeth: { 36: { condition: 'CARIES', surfaces: ['O'] } }, history: [] }),
    setTooth: (...a: unknown[]) => { setTooth(...a); return Promise.resolve({ dentition: 'PERMANENT', teeth: {}, history: [] }); },
  },
}));
vi.mock('@/permissions/Can', () => ({ useCan: () => true, Can: ({ children }: { children: React.ReactNode }) => children }));
const { DentalChartPanel } = await import('@/modules/charting/DentalChartPanel');

describe('dental chart', () => {
  it('draws a tooth with its number', () => {
    render(<ToothGlyph number={36} tooth={{ condition: 'CARIES', surfaces: ['O'] }} />);
    expect(screen.getByRole('button', { name: '36' })).toBeTruthy();
  });
  it('shows all 32 adult teeth and saves a tooth', async () => {
    render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><DentalChartPanel patientId="p1" clinicId="c1" /></MemoryRouter></QueryClientProvider>);
    await waitFor(() => expect(screen.getAllByRole('button', { name: /^[1-4][1-8]$/ })).toHaveLength(32));
    fireEvent.click(screen.getByRole('button', { name: '11' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByText('Crown'));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(setTooth).toHaveBeenCalledWith('p1', '11', expect.objectContaining({ condition: 'CROWN' })));
  });
});

describe('charts', () => {
  it('draws growth percentiles with the child’s points', () => {
    const curve: CurvePoint[] = Array.from({ length: 61 }, (_, m) => ({ month: m, p3: 3 + m * 0.2, p15: 3.5 + m * 0.2, p50: 4 + m * 0.22, p85: 4.5 + m * 0.24, p97: 5 + m * 0.25 }));
    const points: GrowthPoint[] = [{ id: 'a', source: 'ENTRY', date: '2026-01-01', ageMonths: 6, weightKg: 7.5, z: { WFA: 0.1 }, percentile: { WFA: 54 } }];
    const { container } = render(<GrowthChart curve={curve} points={points} indicator="WFA" ariaLabel="Weight" />);
    expect(screen.getByRole('img', { name: 'Weight' })).toBeTruthy();
    expect(container.querySelectorAll('circle')).toHaveLength(1);
  });
  it('draws a lab trend with out-of-range points in red', () => {
    const s: LabSeries = {
      name: 'HbA1c', unit: '%', anyAbnormal: true, change: -0.9,
      points: [{ at: '2026-01-01T00:00:00Z', value: 8.1, text: '8.1', flag: 'HIGH', refLow: 4, refHigh: 5.6, orderId: 'a' },
        { at: '2026-04-01T00:00:00Z', value: 7.2, text: '7.2', flag: 'HIGH', refLow: 4, refHigh: 5.6, orderId: 'b' }],
      latest: { at: '2026-04-01T00:00:00Z', value: 7.2, text: '7.2', flag: 'HIGH', orderId: 'b' },
    };
    const { container } = render(<TrendChart s={s} ariaLabel="HbA1c" />);
    expect(container.querySelectorAll('circle')).toHaveLength(2);
    expect(container.querySelector('rect')).toBeTruthy(); // reference range band
  });
});
