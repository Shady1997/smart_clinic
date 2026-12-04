import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import i18n from '../../src/localization/i18n';

const select = vi.fn();
const cairo = { id: 'c1', organizationId: 'o1', name: 'Cairo Clinic', address: { city: 'Cairo' }, specialtyCode: 'CARDIOLOGY' };
const alex = { id: 'c2', organizationId: 'o1', name: 'Alexandria Clinic', address: { city: 'Alexandria' } };
vi.mock('@/modules/organization/WorkspaceContext', () => ({
  useWorkspace: () => ({
    workspaces: [{ organization: { id: 'o1' }, organizationRoles: ['ORG_OWNER'], clinics: [{ clinic: cairo, roles: ['DOCTOR'] }, { clinic: alex, roles: ['DOCTOR'] }] }],
    organization: { id: 'o1' }, clinic: cairo, select,
    permissions: new Set(['CLINIC_CREATE', 'CLINIC_SETTINGS_UPDATE']),
  }),
}));
const { ClinicsPage } = await import('../../src/modules/organization/ClinicsPage');

describe('Clinics page (one doctor, several cities)', () => {
  it('lists every clinic, marks the current one, and switches to another', async () => {
    await i18n.changeLanguage('en');
    render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><ClinicsPage /></MemoryRouter></QueryClientProvider>);
    expect(screen.getByText('Cairo Clinic')).toBeInTheDocument();
    expect(screen.getByText('Alexandria Clinic')).toBeInTheDocument();
    expect(screen.getByText('Current')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add clinic' })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Open this clinic' }));
    expect(select).toHaveBeenCalledWith({ organizationId: 'o1', clinicId: 'c2' });
  });

  it('opens the add-clinic form', async () => {
    render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><ClinicsPage /></MemoryRouter></QueryClientProvider>);
    fireEvent.click(screen.getByRole('button', { name: 'Add clinic' }));
    expect(await screen.findByLabelText(/Clinic name/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled();   // name required
  });
});
