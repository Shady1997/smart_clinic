import type { InvoiceLine } from './invoicingApi';

/** Same arithmetic as the server (InvoiceMath): VAT on the price after discount, rounded half-up. */
export function lineTotals(unitPriceMinor: number, quantity: number, discountMinor: number, taxRatePercent: number) {
  const gross = unitPriceMinor * quantity;
  const discount = Math.min(Math.max(0, discountMinor), gross);
  const net = gross - discount;
  const tax = Math.round((net * taxRatePercent) / 100);
  return { gross, discount, net, tax, total: net + tax };
}

export function invoiceTotals(lines: Pick<InvoiceLine, 'unitPriceMinor' | 'quantity' | 'discountMinor' | 'taxRatePercent'>[]) {
  return lines.reduce((s, l) => {
    const x = lineTotals(l.unitPriceMinor, l.quantity, l.discountMinor, l.taxRatePercent);
    return { subtotal: s.subtotal + x.gross, discount: s.discount + x.discount, tax: s.tax + x.tax, total: s.total + x.total };
  }, { subtotal: 0, discount: 0, tax: 0, total: 0 });
}
