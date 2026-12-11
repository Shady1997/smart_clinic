import { api } from '@/services/api';
import type { LoyaltyProgram, LoyaltySummary, LoyaltyTransaction } from '@/types/api';

export const loyaltyApi = {
  program: () => api<LoyaltyProgram>({ url: '/loyalty/program' }),
  saveProgram: (p: LoyaltyProgram) => api<LoyaltyProgram>({ method: 'PUT', url: '/loyalty/program', data: p }),
  patient: (patientId: string) => api<LoyaltySummary>({ url: `/loyalty/patients/${patientId}` }),
  adjust: (patientId: string, points: number, note: string) =>
    api<LoyaltyTransaction>({ method: 'POST', url: `/loyalty/patients/${patientId}/adjust`, data: { points, note } }),
  mine: () => api<LoyaltySummary[]>({ url: '/me/loyalty' }),
};

/** Same rule as the server (LoyaltyMath.quote): limited by the balance, the largest discount and the minimum. */
export function pointsQuote(p: LoyaltyProgram | undefined, balance: number, wanted: number, priceMinor: number) {
  if (!p || !p.enabled || priceMinor <= 0 || p.pointValueMinor <= 0) return { points: 0, discountMinor: 0 };
  const usable = Math.min(Math.max(wanted, 0), balance);
  if (usable < p.minRedeemPoints) return { points: 0, discountMinor: 0 };
  const cap = Math.floor((priceMinor * p.maxDiscountPercent) / 100);
  const points = Math.min(usable, Math.floor(cap / p.pointValueMinor));
  if (points < p.minRedeemPoints || points <= 0) return { points: 0, discountMinor: 0 };
  return { points, discountMinor: points * p.pointValueMinor };
}
