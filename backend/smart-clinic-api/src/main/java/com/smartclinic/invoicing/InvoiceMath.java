package com.smartclinic.invoicing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Invoice arithmetic in minor units (piasters). Pure; unit-tested. */
public final class InvoiceMath {
    private InvoiceMath() {}

    /** Fills tax and total of a line; VAT is charged on the price after discount, rounded half-up. */
    public static void line(PatientInvoice.Line l) {
        long gross = Math.multiplyExact(l.getUnitPriceMinor(), (long) l.getQuantity());
        long discount = Math.min(Math.max(0, l.getDiscountMinor()), gross);
        l.setDiscountMinor(discount);
        long net = gross - discount;
        long tax = BigDecimal.valueOf(net).multiply(BigDecimal.valueOf(l.getTaxRatePercent()))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
        l.setTaxMinor(tax);
        l.setTotalMinor(net + tax);
    }

    public static void totals(PatientInvoice inv) {
        long subtotal = 0, discount = 0, tax = 0, total = 0;
        for (var l : inv.getLines()) {
            line(l);
            subtotal += l.getUnitPriceMinor() * l.getQuantity();
            discount += l.getDiscountMinor();
            tax += l.getTaxMinor();
            total += l.getTotalMinor();
        }
        inv.setSubtotalMinor(subtotal);
        inv.setDiscountMinor(discount);
        inv.setTaxMinor(tax);
        inv.setTotalMinor(total);
        long paid = inv.getPayments().stream().filter(p -> !p.isVoided()).mapToLong(PatientInvoice.Payment::getAmountMinor).sum();
        inv.setPaidMinor(paid);
        inv.setBalanceMinor(total - paid);
        allocate(inv.getInstalments(), paid);
    }

    /** Splits an amount into n monthly instalments from the first due date; the last one takes the remainder. */
    public static List<PatientInvoice.Instalment> plan(long amountMinor, int count, LocalDate firstDue) {
        if (count < 2 || count > 24) throw new IllegalArgumentException("count");
        long each = amountMinor / count;
        List<PatientInvoice.Instalment> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            var x = new PatientInvoice.Instalment();
            x.setDueDate(firstDue.plusMonths(i));
            x.setAmountMinor(i == count - 1 ? amountMinor - each * (count - 1) : each);
            out.add(x);
        }
        return out;
    }

    /** Payments cover the earliest instalments first. */
    public static void allocate(List<PatientInvoice.Instalment> instalments, long paidMinor) {
        long left = paidMinor;
        for (var i : instalments.stream().sorted(Comparator.comparing(PatientInvoice.Instalment::getDueDate)).toList()) {
            long take = Math.min(left, i.getAmountMinor());
            i.setPaidMinor(take);
            left -= take;
        }
    }

    /** Amount due by {@code day}: unpaid parts of instalments due on or before it (no plan: the whole balance). */
    public static long dueBy(PatientInvoice inv, LocalDate day) {
        if (inv.getInstalments().isEmpty()) return inv.getBalanceMinor();
        return inv.getInstalments().stream().filter(i -> !i.getDueDate().isAfter(day))
                .mapToLong(i -> i.getAmountMinor() - i.getPaidMinor()).sum();
    }
}
