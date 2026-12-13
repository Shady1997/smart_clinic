import { api } from '@/services/api';

export type ClaimStatus = 'DRAFT' | 'SUBMITTED' | 'APPROVED' | 'PARTIALLY_APPROVED' | 'REJECTED' | 'PAID';
export interface InsuranceCompany { id: string; name: string; phone?: string; email?: string; defaultCoveragePercent: number; active: boolean; notes?: string }
export interface Coverage { id: string; patientId: string; companyId: string; companyName: string; memberNumber: string; planName?: string; coveragePercent?: number; validFrom?: string; validTo?: string; active: boolean }
export interface ClaimLine { description: string; code?: string; amountMinor: number }
export interface Claim {
  id: string; claimNumber: string; patientId: string; patientName?: string; companyName: string; memberNumber: string; visitId?: string;
  serviceDate: string; currency: string; lines: ClaimLine[]; totalMinor: number; coveragePercent: number; claimedMinor: number;
  patientShareMinor: number; approvedMinor?: number; paidMinor: number; status: ClaimStatus; rejectionReason?: string; notes?: string;
  createdAt: string; history: { status: ClaimStatus; note?: string; byName?: string; at: string }[];
}
export interface ClaimsSummary { counts: Record<ClaimStatus, number>; awaitingMinor: number; approvedUnpaidMinor: number; paidThisMonthMinor: number; currency: string }

export const NEXT_STATUS: Record<ClaimStatus, ClaimStatus[]> = {
  DRAFT: ['SUBMITTED'], SUBMITTED: ['APPROVED', 'PARTIALLY_APPROVED', 'REJECTED'], APPROVED: ['PAID'], PARTIALLY_APPROVED: ['PAID'], REJECTED: ['SUBMITTED'], PAID: [],
};

export const insuranceApi = {
  companies: () => api<InsuranceCompany[]>({ url: '/insurance/companies' }),
  saveCompany: (c: Partial<InsuranceCompany>, id?: string) => api<InsuranceCompany>({ method: id ? 'PUT' : 'POST', url: id ? `/insurance/companies/${id}` : '/insurance/companies', data: c }),
  coverage: (patientId: string) => api<Coverage[]>({ url: `/insurance/patients/${patientId}/coverage` }),
  saveCoverage: (patientId: string, c: Partial<Coverage>, id?: string) =>
    api<Coverage>({ method: id ? 'PUT' : 'POST', url: id ? `/insurance/patients/${patientId}/coverage/${id}` : `/insurance/patients/${patientId}/coverage`, data: c }),
  claims: (status?: ClaimStatus, patientId?: string) => api<Claim[]>({ url: '/insurance/claims', params: { status, patientId } }),
  createClaim: (c: { patientId: string; coverageId: string; visitId?: string; serviceDate?: string; lines: ClaimLine[]; notes?: string }) =>
    api<Claim>({ method: 'POST', url: '/insurance/claims', data: c }),
  setStatus: (id: string, status: ClaimStatus, extra: { approvedMinor?: number; paidMinor?: number; note?: string }) =>
    api<Claim>({ method: 'POST', url: `/insurance/claims/${id}/status`, data: { status, ...extra } }),
  summary: () => api<ClaimsSummary>({ url: '/insurance/summary' }),
};
