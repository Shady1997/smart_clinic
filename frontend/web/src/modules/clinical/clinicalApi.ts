import { api } from '@/services/api';
import type { LabValue, WorklistRow,
  ExamOrder, HistoryCategory, HistoryEntry, MedicalVisit, OrderCategory, PageResult, TimelineItem,
  VisitAmendment, VisitContent, VisitSummary, VisitType,
} from '@/types/api';

export interface HistoryInput {
  category: HistoryCategory; title: string; details?: string; severity?: HistoryEntry['severity'];
  reaction?: string; onsetDate?: string; version?: number;
}
export interface OrderInput {
  category: OrderCategory; testName: string; priority: 'ROUTINE' | 'URGENT'; clinicalIndication?: string; instructions?: string;
}

const blankToUndefined = <T extends object>(o: T) =>
  Object.fromEntries(Object.entries(o).map(([k, v]) => [k, v === '' ? undefined : v])) as T;

export const clinicalApi = {
  visits: (patientId: string, page = 0) =>
    api<PageResult<VisitSummary>>({ url: `/patients/${patientId}/visits`, params: { page, size: 20 } }),
  timeline: (patientId: string) => api<TimelineItem[]>({ url: `/patients/${patientId}/timeline` }),
  startVisit: (patientId: string, visitType: VisitType, chiefComplaint?: string, templateCode?: string) =>
    api<MedicalVisit>({ method: 'POST', url: `/patients/${patientId}/visits`, data: { visitType, chiefComplaint, templateCode } }),
  changeTemplate: (visitId: string, templateCode: string | null, version: number) =>
    api<MedicalVisit>({ method: 'PUT', url: `/visits/${visitId}/template`, data: { templateCode, version } }),
  visit: (id: string) => api<MedicalVisit>({ url: `/visits/${id}` }),
  saveDraft: (id: string, visitType: VisitType, content: VisitContent, version: number) =>
    api<MedicalVisit>({ method: 'PUT', url: `/visits/${id}`, data: { visitType, content, version } }),
  finalize: (id: string, version: number) => api<MedicalVisit>({ method: 'POST', url: `/visits/${id}/finalize`, data: { version } }),
  discard: (id: string) => api<void>({ method: 'DELETE', url: `/visits/${id}` }),
  amend: (id: string, reason: string, content: VisitContent, version: number) =>
    api<MedicalVisit>({ method: 'POST', url: `/visits/${id}/amendments`, data: { reason, content, version } }),
  amendments: (id: string) => api<VisitAmendment[]>({ url: `/visits/${id}/amendments` }),

  history: (patientId: string) => api<HistoryEntry[]>({ url: `/patients/${patientId}/history` }),
  addHistory: (patientId: string, e: HistoryInput) =>
    api<HistoryEntry>({ method: 'POST', url: `/patients/${patientId}/history`, data: blankToUndefined(e) }),
  updateHistory: (patientId: string, id: string, e: HistoryInput) =>
    api<HistoryEntry>({ method: 'PUT', url: `/patients/${patientId}/history/${id}`, data: blankToUndefined(e) }),
  historyStatus: (patientId: string, id: string, status: HistoryEntry['status']) =>
    api<HistoryEntry>({ method: 'PUT', url: `/patients/${patientId}/history/${id}/status`, data: { status } }),

  visitOrders: (visitId: string) => api<ExamOrder[]>({ url: `/visits/${visitId}/orders` }),
  patientOrders: (patientId: string) => api<ExamOrder[]>({ url: `/patients/${patientId}/orders` }),
  placeOrder: (visitId: string, o: OrderInput) =>
    api<ExamOrder>({ method: 'POST', url: `/visits/${visitId}/orders`, data: blankToUndefined(o) }),
  resultOrder: (orderId: string, resultSummary: string, abnormal: boolean) =>
    api<ExamOrder>({ method: 'POST', url: `/orders/${orderId}/result`, data: { resultSummary, abnormal } }),
  resultValues: (orderId: string, resultSummary: string, values: LabValue[]) =>
    api<ExamOrder>({ method: 'POST', url: `/orders/${orderId}/result`, data: { resultSummary: resultSummary || undefined, values } }),
  worklist: (resulted: boolean) => api<WorklistRow[]>({ url: '/orders', params: { resulted } }),
  cancelOrder: (orderId: string, reason: string) =>
    api<ExamOrder>({ method: 'POST', url: `/orders/${orderId}/cancel`, data: { reason } }),
};

export const emptyContent = (): VisitContent => ({ symptoms: [], vitals: {}, diagnoses: [], specialtyValues: {} });
