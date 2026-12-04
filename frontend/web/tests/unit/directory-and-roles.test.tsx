import { describe, expect, it, vi } from 'vitest';
import { readFileSync } from 'fs';
import { join } from 'path';
import { fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import i18n from '../../src/localization/i18n';
import en from '../../src/localization/en.json';
import ar from '../../src/localization/ar.json';
import { onlinePrice } from '../../src/modules/appointments/onlinePrice';
import { groupPermissions } from '../../src/modules/roles/rolesApi';
import type { Permission } from '../../src/types/api';

vi.mock('@/modules/directory/directoryApi', () => ({
  directoryApi: {
    cities: vi.fn().mockResolvedValue(['Cairo', 'Alexandria']),
    search: vi.fn().mockResolvedValue({
      page: 0, size: 20, total: 2, items: [
        { id: 'c1', name: 'Heart Clinic', city: 'Cairo', area: 'Nasr City', specialtyCode: 'CARDIOLOGY', currency: 'EGP',
          timezone: 'Africa/Cairo', bookableDoctors: 1, lowestFeeMinor: 30000, lowestOnlinePriceMinor: 27000, bestOnlineDiscountPercent: 10, connected: false },
        { id: 'c2', name: 'Skin Clinic', city: 'Cairo', specialtyCode: 'DERMATOLOGY', currency: 'EGP', phone: '+20225551234',
          bookableDoctors: 0, lowestFeeMinor: 0, lowestOnlinePriceMinor: 0, bestOnlineDiscountPercent: 0, connected: false },
      ],
    }),
    clinic: vi.fn(), availability: vi.fn(), book: vi.fn(),
  },
}));
vi.mock('@/modules/organization/WorkspaceContext', () => ({
  useWorkspace: () => ({ permissions: new Set(['ROLE_MANAGE', 'PATIENT_VIEW', 'APPOINTMENT_VIEW']) }),
}));
vi.mock('@/modules/roles/rolesApi', async (orig) => ({
  ...(await orig<typeof import('../../src/modules/roles/rolesApi')>()),
  rolesApi: {
    catalog: vi.fn().mockResolvedValue({
      systemRoles: [{ code: 'RECEPTIONIST', scope: 'CLINIC', permissions: ['PATIENT_VIEW', 'APPOINTMENT_VIEW'] }],
      clinicPermissions: ['PATIENT_VIEW', 'PATIENT_EXPORT', 'APPOINTMENT_VIEW'],
    }),
    list: vi.fn().mockResolvedValue([{ id: 'r1', name: 'Front desk plus', clinicId: 'c1', permissions: ['PATIENT_VIEW'] }]),
    create: vi.fn(), update: vi.fn(), remove: vi.fn(),
  },
}));
const { FindClinicPage } = await import('../../src/modules/directory/FindClinicPage');
const { RolesPage } = await import('../../src/modules/roles/RolesPage');
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient()}><MemoryRouter>{ui}</MemoryRouter></QueryClientProvider>);

describe('online price', () => {
  it('matches the server rule (rounding half up, capped at 50%)', () => {
    expect(onlinePrice(30000, 10)).toBe(27000);
    expect(onlinePrice(2505, 10)).toBe(2254);
    expect(onlinePrice(30000, 90)).toBe(15000);
    expect(onlinePrice(0, 10)).toBe(0);
  });
});

describe('Find a clinic', () => {
  it('lists clinics with the online discount and a phone number when online booking is off', async () => {
    await i18n.changeLanguage('en');
    wrap(<FindClinicPage />);
    expect(await screen.findByText('Heart Clinic')).toBeInTheDocument();
    expect(screen.getByText('10% off online')).toBeInTheDocument();
    expect(screen.getByText('when you book online')).toBeInTheDocument();
    expect(screen.getByText('2 clinics found')).toBeInTheDocument();
    const skin = screen.getByText('Skin Clinic').closest('.MuiCard-root') as HTMLElement;
    expect(within(skin).queryByRole('button', { name: 'Book an appointment' })).toBeNull();
    expect(within(skin).getByText('+20225551234')).toBeInTheDocument();
  });
});

describe('Roles & permissions', () => {
  it('shows custom roles and only lets you give permissions you hold', async () => {
    await i18n.changeLanguage('en');
    wrap(<RolesPage />);
    expect(await screen.findByText('Front desk plus')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'New role' }));
    const exportBox = await screen.findByRole('checkbox', { name: /Export patient records/ });
    expect(exportBox).toBeDisabled();                                     // not held by this user
    expect(screen.getByRole('checkbox', { name: /See patients/ })).not.toBeDisabled();
  });

  it('groups permissions and keeps unknown ones visible', () => {
    const g = groupPermissions(['PATIENT_VIEW', 'PAYMENT_VIEW', 'SOMETHING_NEW' as Permission]);
    expect(g.map((x) => x.key)).toEqual(['patients', 'payments', 'other']);
  });
});

describe('every backend permission has wording', () => {
  it('in English and Arabic (name + explanation)', () => {
    const java = readFileSync(join(__dirname, '../../../../backend/smart-clinic-api/src/main/java/com/smartclinic/authorization/Permission.java'), 'utf8');
    const codes = [...java.matchAll(/^\s{4}([A-Z_]+)\((CLINIC|ORGANIZATION)\)/gm)].map((m) => m[1]);
    expect(codes.length).toBeGreaterThan(30);
    type P = Record<string, { label?: string; hint?: string }>;
    const missing = codes.filter((c) => !(en.permissions as P)[c]?.label || !(en.permissions as P)[c]?.hint
      || !(ar.permissions as P)[c]?.label || !(ar.permissions as P)[c]?.hint);
    expect(missing).toEqual([]);
  });
});
