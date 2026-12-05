import { describe, expect, it, vi } from 'vitest';
import { readFileSync } from 'fs';
import { join } from 'path';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import i18n from '../../src/localization/i18n';
import en from '../../src/localization/en.json';
import ar from '../../src/localization/ar.json';
import { internationalDigits, waLink } from '../../src/services/whatsapp';
import { reportCsv } from '../../src/modules/reports/reportCsv';
import { SPECIALTIES } from '../../src/modules/specialty/specialties';
import type { PublicClinicPage, ReportSummary } from '../../src/types/api';

const saveDoctor = vi.fn();
const publishDoctor = vi.fn();
const draft = { title: 'د.', displayName: 'منى عادل', specialtyCode: 'DENTISTRY', headline: 'تجميل الأسنان', education: [], languages: [], services: [] };
vi.mock('@/modules/profiles/profilesApi', async (orig) => ({
  ...(await orig<typeof import('../../src/modules/profiles/profilesApi')>()),
  profilesApi: {
    myDoctor: vi.fn().mockResolvedValue({ draft, unpublishedChanges: true, accountName: 'Mona' }),
    saveDoctor: (...a: unknown[]) => { saveDoctor(...a); return Promise.resolve({ draft, unpublishedChanges: true }); },
    publishDoctor: () => { publishDoctor(); return Promise.resolve({ draft, published: draft, unpublishedChanges: false }); },
    previewDoctor: vi.fn().mockResolvedValue({
      userId: 'd1', title: 'د.', name: 'منى عادل', specialtyCode: 'DENTISTRY', headline: 'تجميل الأسنان', bookable: true,
      feeMinor: 30000, onlinePriceMinor: 27000, onlineDiscountPercent: 10, requirePrepayment: false, slotMinutes: 20, hours: [],
    }),
    doctorPhoto: vi.fn(), removeDoctorPhoto: vi.fn(),
  },
}));
const record = vi.fn();
vi.mock('@/modules/cashdesk/cashApi', async (orig) => ({
  ...(await orig<typeof import('../../src/modules/cashdesk/cashApi')>()),
  cashApi: { record: (e: unknown) => { record(e); return Promise.resolve({ id: 'e1', receiptNumber: 1, type: 'INCOME' }); } },
}));
vi.mock('@/modules/organization/WorkspaceContext', () => ({
  useWorkspace: () => ({ clinic: { id: 'c1', currency: 'EGP', name: 'Smile' }, organization: { id: 'o1', countryCode: 'EG' }, permissions: new Set(), clinicRoles: ['DOCTOR'] }),
}));
const { PublicClinicView } = await import('../../src/modules/profiles/PublicClinicView');
const { DoctorProfilePage } = await import('../../src/modules/profiles/DoctorProfilePage');
const { EntryDialog } = await import('../../src/modules/cashdesk/EntryDialog');
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient()}><MemoryRouter>{ui}</MemoryRouter></QueryClientProvider>);

describe('specialties', () => {
  it('match the server list and are named in Arabic and English', () => {
    const java = readFileSync(join(__dirname, '../../../../backend/smart-clinic-api/src/main/java/com/smartclinic/specialty/Specialties.java'), 'utf8');
    const block = java.slice(java.indexOf('List.of('), java.indexOf(');', java.indexOf('List.of(')));
    const server = [...block.matchAll(/"([A-Z_]+)"/g)].map((m) => m[1]);
    expect([...SPECIALTIES]).toEqual(server);
    for (const s of SPECIALTIES) {
      expect((en.specialties as Record<string, string>)[s]).toBeTruthy();
      expect((ar.specialties as Record<string, string>)[s]).toBeTruthy();
    }
    expect((ar.specialties as Record<string, string>).DENTISTRY).toBe('اسنان');
    expect((ar.specialties as Record<string, string>).INTERNAL_MEDICINE).toBe('باطنة');
  });
});

describe('WhatsApp links (no API needed)', () => {
  it('turns local numbers into international ones', () => {
    expect(internationalDigits('0100 123 4567')).toBe('201001234567');
    expect(internationalDigits('+20 100 123 4567')).toBe('201001234567');
    expect(internationalDigits('٠١٠٠١٢٣٤٥٦٧')).toBe('201001234567');
    expect(internationalDigits('0501234567', 'SA')).toBe('966501234567');
    expect(internationalDigits('12')).toBeNull();
    expect(waLink('01001234567', 'موعدك غدًا')).toBe(`https://wa.me/201001234567?text=${encodeURIComponent('موعدك غدًا')}`);
    expect(waLink(undefined)).toBeNull();
  });
});

describe('report CSV', () => {
  it('opens in Excel with Arabic and never runs formulas', () => {
    const r = {
      from: '2026-12-01', to: '2026-12-01', currency: 'EGP',
      totals: { deskIncomeMinor: 25050, onlineIncomeMinor: 0, refundMinor: 0, expenseMinor: 0, netMinor: 25050, appointments: 1, completed: 1, cancelled: 0, noShows: 0, onlineBookings: 0, visits: 1, newPatients: 1 },
      days: [{ date: '2026-12-01', deskIncomeMinor: 25050, onlineIncomeMinor: 0, refundMinor: 0, expenseMinor: 0, netMinor: 25050, appointments: 1, completed: 1, visits: 1, newPatients: 1 }],
      doctors: [{ doctorId: 'd1', doctorName: '=HYPERLINK("x")', incomeMinor: 25050, appointments: 1, completed: 1, visits: 1 }],
      methods: [], categories: [],
    } as ReportSummary;
    const csv = reportCsv(r, i18n.t.bind(i18n), 2);
    expect(csv.startsWith('﻿')).toBe(true);
    expect(csv).toContain('2026-12-01,250.50,0.00');
    expect(csv).toContain(`"'=HYPERLINK(""x"")"`);
  });
});

const page: PublicClinicPage = {
  clinicId: 'c1', slug: 'smile', name: 'عيادة سمايل', city: 'القاهرة', area: 'مدينة نصر', whatsapp: '01001234567', phone: '+20225551234',
  specialtyCode: 'DENTISTRY', specialtyCodes: ['LASER'], currency: 'EGP', listed: true, preview: false, tagline: 'ابتسامة أجمل',
  doctors: [{ userId: 'd1', title: 'د.', name: 'منى عادل', specialtyCode: 'DENTISTRY', bookable: true, feeMinor: 30000, onlinePriceMinor: 27000,
    onlineDiscountPercent: 10, requirePrepayment: false, slotMinutes: 20, hours: [{ day: 'SATURDAY', start: '10:00', end: '14:00' }] }],
};

describe('clinic page as patients see it', () => {
  it('shows the doctor, the online discount, WhatsApp and booking (Arabic)', async () => {
    await i18n.changeLanguage('ar');
    const onBook = vi.fn();
    wrap(<PublicClinicView page={page} onBook={onBook} />);
    expect(screen.getByRole('heading', { name: 'عيادة سمايل' })).toBeInTheDocument();
    expect(screen.getByText('د. منى عادل')).toBeInTheDocument();
    expect(screen.getAllByText('اسنان').length).toBeGreaterThan(0);
    expect(screen.getByText('ليزر')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /تواصل على واتساب/ }).getAttribute('href')).toMatch(/^https:\/\/wa\.me\/201001234567\?text=/);
    fireEvent.click(screen.getByRole('button', { name: 'احجز أونلاين' }));
    expect(onBook).toHaveBeenCalledWith(expect.objectContaining({ userId: 'd1' }));
  });
});

describe('doctor profile: preview then accept', () => {
  it('saves the draft, shows the patient view, and publishes on accept', async () => {
    await i18n.changeLanguage('en');
    wrap(<DoctorProfilePage />);
    expect(await screen.findByDisplayValue('منى عادل')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Preview as patients see it' }));
    await waitFor(() => expect(saveDoctor).toHaveBeenCalledWith(expect.objectContaining({ displayName: 'منى عادل', specialtyCode: 'DENTISTRY' })));
    expect(await screen.findByText('Preview — this is what patients will see')).toBeInTheDocument();
    expect(await screen.findByText('د. منى عادل')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Accept and publish' }));
    await waitFor(() => expect(publishDoctor).toHaveBeenCalled());
  });
});

describe('cash desk entry', () => {
  it('converts the amount to minor units and requires a description for other expenses', async () => {
    await i18n.changeLanguage('en');
    wrap(<EntryDialog currency="EGP" prefill={{ type: 'EXPENSE' }} onClose={() => {}} onSaved={() => {}} />);
    const amount = screen.getByLabelText(/Amount/);
    fireEvent.change(amount, { target: { value: '0' } });
    expect(screen.getByText('Enter an amount greater than zero.')).toBeInTheDocument();
    fireEvent.change(amount, { target: { value: '250.50' } });
    const save = screen.getByRole('button', { name: 'Save' });
    expect(save).toBeDisabled(); // "Other" expense needs a description
    fireEvent.change(screen.getByLabelText(/What was it for/), { target: { value: 'Gloves' } });
    expect(save).toBeEnabled();
    fireEvent.click(save);
    await waitFor(() => expect(record).toHaveBeenCalledWith(expect.objectContaining({ type: 'EXPENSE', amountMinor: 25050, method: 'CASH', description: 'Gloves' })));
  });
});
