import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import i18n from '@/localization/i18n';
import { PatientPointsCard } from '@/modules/loyalty/PatientPointsCard';

const adjust = vi.fn(async () => undefined);
vi.mock('@/modules/loyalty/loyaltyApi', async (orig) => ({
  ...(await orig<typeof import('@/modules/loyalty/loyaltyApi')>()),
  loyaltyApi: {
    patient: async () => ({ points: 1, valueMinor: 100, currency: 'EGP', expiringPoints: 0, history: [],
      program: { enabled: true, pointsPerVisit: 10, amountPerPointMinor: 0, pointValueMinor: 100, minRedeemPoints: 50, maxDiscountPercent: 50, expiryMonths: 12, onlineRedemption: true } }),
    adjust: (...a: unknown[]) => adjust(...(a as [])),
  },
}));
vi.mock('@/modules/organization/WorkspaceContext', () => ({ useWorkspace: () => ({ permissions: new Set(['CASH_MANAGE']) }) }));

describe('adding points for a patient', () => {
  it('shows the reason field, asks for it, then saves', async () => {
    await i18n.changeLanguage('ar');
    render(<QueryClientProvider client={new QueryClient()}><PatientPointsCard patientId="p1" /></QueryClientProvider>);
    await userEvent.click(await screen.findByRole('button', { name: 'إضافة أو خصم نقاط' }));
    await userEvent.type(screen.getByLabelText(/النقاط/), '٥٠');
    const save = screen.getByRole('button', { name: 'حفظ التغييرات' });
    expect(save).toHaveProperty('disabled', true);
    expect(screen.getByText('اكتب السبب لتتمكن من الحفظ.')).toBeTruthy();
    await userEvent.type(screen.getByLabelText(/السبب/), 'هدية');
    expect(save).toHaveProperty('disabled', false);
    await userEvent.click(save);
    expect(adjust).toHaveBeenCalledWith('p1', 50, 'هدية');
  });
});
