import { api } from '@/services/api';
import type { StockBatch, StockKind } from './inventoryApi';

export interface Supplier { id: string; name: string; contactName?: string; phone?: string; email?: string; taxId?: string; address?: string; note?: string }
export type SupplierInput = Omit<Supplier, 'id'>;
export type PoStatus = 'DRAFT' | 'ORDERED' | 'PARTLY_RECEIVED' | 'RECEIVED' | 'CANCELLED';
export interface PoLine { itemId: string; itemName: string; unit?: string; quantity: number; received: number; unitCostMinor: number }
export interface PurchaseOrder {
  id: string; number?: string; supplierId: string; supplierName: string; status: PoStatus; lines: PoLine[]; expectedOn?: string; note?: string;
  totalMinor: number; orderedAt?: string; receivedAt?: string; byName?: string; createdAt: string;
}
export interface OrderInput { supplierId: string; lines: { itemId: string; quantity: number; unitCostMinor: number }[]; expectedOn?: string; note?: string }
export interface ReceiveLine { line: number; quantity: number; batchNo?: string; expiry?: string }
export interface Suggestion { itemId: string; name: string; unit?: string; available: number; reorderLevel: number; suggested: number; lastCostMinor?: number }
export interface TransferLine { fromItemId: string; itemName: string; kind: StockKind; unit?: string; quantity: number; batches: StockBatch[] }
export interface StockTransfer {
  id: string; number: string; fromClinicId: string; fromClinicName?: string; toClinicId: string; toClinicName?: string;
  status: 'SENT' | 'RECEIVED' | 'CANCELLED'; lines: TransferLine[]; note?: string; sentAt: string; sentByName?: string; receivedAt?: string; receivedByName?: string;
}

const b = '/inventory';
export const purchasingApi = {
  suppliers: () => api<Supplier[]>({ url: `${b}/suppliers` }),
  addSupplier: (s: SupplierInput) => api<Supplier>({ method: 'POST', url: `${b}/suppliers`, data: s }),
  saveSupplier: (id: string, s: SupplierInput) => api<Supplier>({ method: 'PUT', url: `${b}/suppliers/${id}`, data: s }),
  archiveSupplier: (id: string) => api<void>({ method: 'DELETE', url: `${b}/suppliers/${id}` }),
  orders: (open = false) => api<PurchaseOrder[]>({ url: `${b}/purchase-orders`, params: { open } }),
  suggestions: () => api<Suggestion[]>({ url: `${b}/purchase-orders/suggestions` }),
  create: (o: OrderInput) => api<PurchaseOrder>({ method: 'POST', url: `${b}/purchase-orders`, data: o }),
  update: (id: string, o: OrderInput) => api<PurchaseOrder>({ method: 'PUT', url: `${b}/purchase-orders/${id}`, data: o }),
  place: (id: string) => api<PurchaseOrder>({ method: 'POST', url: `${b}/purchase-orders/${id}/place` }),
  receive: (id: string, lines: ReceiveLine[]) => api<PurchaseOrder>({ method: 'POST', url: `${b}/purchase-orders/${id}/receive`, data: lines }),
  cancel: (id: string) => api<PurchaseOrder>({ method: 'POST', url: `${b}/purchase-orders/${id}/cancel` }),
  transfers: () => api<StockTransfer[]>({ url: `${b}/transfers` }),
  send: (toClinicId: string, lines: { itemId: string; quantity: number }[], note?: string) =>
    api<StockTransfer>({ method: 'POST', url: `${b}/transfers`, data: { toClinicId, lines, note } }),
  receiveTransfer: (id: string) => api<StockTransfer>({ method: 'POST', url: `${b}/transfers/${id}/receive` }),
  cancelTransfer: (id: string) => api<StockTransfer>({ method: 'POST', url: `${b}/transfers/${id}/cancel` }),
};
