package com.smartclinic.appointments.service;

/** Price of a consultation booked online: the fee minus the doctor's online discount, in minor units. */
public final class OnlinePricing {
    public static final int MAX_DISCOUNT_PERCENT = 50;

    private OnlinePricing() {}

    /** Discount is rounded half-up to the smallest currency unit, so 10 % of 25.05 EGP (2505) is 251 → 2254. */
    public static long price(long feeMinor, int discountPercent) {
        if (feeMinor <= 0) return 0;
        int pct = Math.max(0, Math.min(MAX_DISCOUNT_PERCENT, discountPercent));
        long discount = (feeMinor * pct + 50) / 100;
        return feeMinor - discount;
    }

    public static long saving(long feeMinor, int discountPercent) {
        return Math.max(0, feeMinor) - price(feeMinor, discountPercent);
    }
}
