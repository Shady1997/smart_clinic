import { api } from '@/services/api';

export type StockKind = 'MEDICINE' | 'SUPPLY' | 'EQUIPMENT';
export interface StockBatch { batchNo?: string; expiry?: string; quantity: number; costMinor?: number }
export interface StockItem { id: string; name: string; kind: StockKind; unit?: string; medicationId?: string; reorderLevel: number; priceMinor?: number; batches: StockBatch[] }
export interface StockItemView { item: StockItem; available: number; expired: number; low: boolean; nextExpiry?: string; expiringSoon: number }
export interface StockOverview { items: StockItemView[]; lowCount: number; expiringCount: number; expiredCount: number }
export interface StockMovement { id: string; type: 'RECEIVED' | 'DISPENSED' | 'ADJUSTED' | 'EXPIRED_REMOVED' | 'TRANSFER_OUT' | 'TRANSFER_IN'; quantity: number; batchNo?: string; reason?: string; byName?: string; balanceAfter: number; at: string }
export interface ItemInput { name: string; kind: StockKind; unit?: string; reorderLevel?: number; priceMinor?: number }

const base = '/inventory/items';
export const inventoryApi = {
  list: () => api<StockOverview>({ url: base }),
  create: (i: ItemInput) => api<StockItemView>({ method: 'POST', url: base, data: i }),
  update: (id: string, i: ItemInput) => api<StockItemView>({ method: 'PUT', url: `${base}/${id}`, data: i }),
  archive: (id: string) => api<void>({ method: 'DELETE', url: `${base}/${id}` }),
  receive: (id: string, quantity: number, batchNo?: string, expiry?: string) =>
    api<StockItemView>({ method: 'POST', url: `${base}/${id}/receive`, data: { quantity, batchNo: batchNo || undefined, expiry: expiry || undefined } }),
  dispense: (id: string, quantity: number, reason?: string) => api<StockItemView>({ method: 'POST', url: `${base}/${id}/dispense`, data: { quantity, reason } }),
  adjust: (id: string, quantity: number, reason: string) => api<StockItemView>({ method: 'POST', url: `${base}/${id}/adjust`, data: { quantity, reason } }),
  removeExpired: (id: string) => api<StockItemView>({ method: 'POST', url: `${base}/${id}/remove-expired` }),
  movements: (id: string) => api<StockMovement[]>({ url: `${base}/${id}/movements` }),
};
