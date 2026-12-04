/** Same rule as the server (OnlinePricing): discount rounded half-up to the smallest unit, capped at 50 %. */
export function onlinePrice(feeMinor: number, discountPercent: number | undefined): number {
  if (!feeMinor || feeMinor <= 0) return 0;
  const pct = Math.max(0, Math.min(50, discountPercent ?? 0));
  return feeMinor - Math.floor((feeMinor * pct + 50) / 100);
}
