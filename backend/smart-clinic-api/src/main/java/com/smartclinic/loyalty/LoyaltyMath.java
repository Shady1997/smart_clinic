package com.smartclinic.loyalty;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/** Pure calculations, shared by the service and its tests: balance (oldest points used first) and discount. */
public final class LoyaltyMath {
    private LoyaltyMath() {}

    public record Balance(int points, int expiringPoints, Instant nextExpiry) {}
    public record Quote(int points, long discountMinor) {}

    /**
     * Earned points form lots; a redemption uses the oldest lots that haven't expired; a reversal of a redemption
     * gives back a new lot with the redeemed lots' latest expiry (simplified: no expiry if any lot had none).
     */
    public static Balance balance(List<LoyaltyTransaction> history, Instant now, Instant soon) {
        record Lot(int[] left, Instant expires) {}
        Deque<Lot> lots = new ArrayDeque<>();
        var sorted = history.stream().sorted(Comparator.comparing(LoyaltyTransaction::getCreatedAt)).toList();
        for (var t : sorted) {
            if (t.getPoints() > 0) {
                lots.addLast(new Lot(new int[]{t.getPoints()}, t.getExpiresAt()));
            } else if (t.getPoints() < 0) {
                int need = -t.getPoints();
                for (var lot : lots) {
                    if (need == 0) break;
                    if (lot.expires() != null && !lot.expires().isAfter(t.getCreatedAt())) continue; // already expired then
                    int use = Math.min(lot.left()[0], need);
                    lot.left()[0] -= use;
                    need -= use;
                }
                // Points used beyond the balance (e.g. a reversal of earned points already spent) are ignored.
            }
        }
        int total = 0, expiring = 0;
        Instant next = null;
        for (var lot : lots) {
            if (lot.left()[0] <= 0) continue;
            if (lot.expires() != null && !lot.expires().isAfter(now)) continue;
            total += lot.left()[0];
            if (lot.expires() != null && soon != null && !lot.expires().isAfter(soon)) {
                expiring += lot.left()[0];
                if (next == null || lot.expires().isBefore(next)) next = lot.expires();
            }
        }
        return new Balance(total, expiring, next);
    }

    /**
     * Discount for using up to {@code wanted} points on a visit costing {@code priceMinor}: limited by the balance,
     * the program's largest discount, and rounded so no part of a point is lost.
     */
    public static Quote quote(LoyaltyProgram p, int balance, int wanted, long priceMinor) {
        if (p == null || !p.isEnabled() || priceMinor <= 0 || p.getPointValueMinor() <= 0) return new Quote(0, 0);
        int usable = Math.min(Math.max(wanted, 0), balance);
        if (usable < p.getMinRedeemPoints()) return new Quote(0, 0);
        long cap = priceMinor * p.getMaxDiscountPercent() / 100;
        long maxPoints = cap / p.getPointValueMinor();
        int points = (int) Math.min(usable, maxPoints);
        if (points < p.getMinRedeemPoints() || points <= 0) return new Quote(0, 0);
        return new Quote(points, points * p.getPointValueMinor());
    }

    /** Points earned for an amount paid. */
    public static int forPayment(LoyaltyProgram p, long paidMinor) {
        if (p == null || !p.isEnabled() || p.getAmountPerPointMinor() <= 0 || paidMinor <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, paidMinor / p.getAmountPerPointMinor());
    }
}
