package com.smartclinic.invoicing.eta;

import com.smartclinic.invoicing.BillingSettings;
import com.smartclinic.invoicing.PatientInvoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Builds an ETA simplified e-receipt (B2C, receipt type "S", version 1.2) from an issued invoice and computes its
 * UUID. Buyer details are the minimum ETA asks for under the B2C threshold (type P, no national ID); no clinical
 * information appears on the receipt — lines carry the service name only.
 */
public final class EtaReceiptBuilder {
    private EtaReceiptBuilder() {}

    public static Map<String, Object> build(PatientInvoice inv, BillingSettings s, String previousUuid, Instant issuedAt) {
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("dateTimeIssued", issuedAt.truncatedTo(ChronoUnit.SECONDS).toString());
        header.put("receiptNumber", inv.getNumber());
        header.put("uuid", "");
        header.put("previousUUID", previousUuid == null ? "" : previousUuid);
        header.put("referenceOldUUID", "");
        header.put("currency", inv.getCurrency() == null ? "EGP" : inv.getCurrency());
        header.put("exchangeRate", money(0));
        header.put("sOrderNameCode", "");
        header.put("orderdeliveryMode", "");
        header.put("grossWeight", money(0));
        header.put("netWeight", money(0));

        Map<String, Object> docType = new LinkedHashMap<>();
        docType.put("receiptType", "S");
        docType.put("typeVersion", "1.2");

        Map<String, Object> address = new LinkedHashMap<>();
        address.put("country", "EG");
        address.put("governate", "");
        address.put("regionCity", "");
        address.put("street", "");
        address.put("buildingNumber", "");
        Map<String, Object> seller = new LinkedHashMap<>();
        seller.put("rin", nz(s.getTaxRegistrationNumber()));
        seller.put("companyTradeName", nz(s.getLegalName()));
        seller.put("branchCode", nz(s.getBranchCode()));
        seller.put("branchAddress", address);
        seller.put("deviceSerialNumber", nz(s.getEtaPosSerial()));
        seller.put("activityCode", nz(s.getActivityCode()));

        Map<String, Object> buyer = new LinkedHashMap<>();
        buyer.put("type", "P");
        buyer.put("id", "");
        buyer.put("name", "");
        buyer.put("mobileNumber", "");
        buyer.put("paymentNumber", "");

        List<Object> items = new ArrayList<>();
        BigDecimal totalSales = BigDecimal.ZERO, totalDiscount = BigDecimal.ZERO, net = BigDecimal.ZERO, vat = BigDecimal.ZERO, total = BigDecimal.ZERO;
        for (var l : inv.getLines()) {
            BigDecimal qty = BigDecimal.valueOf(l.getQuantity()).setScale(2, RoundingMode.UNNECESSARY);
            BigDecimal unit = money(l.getUnitPriceMinor());
            BigDecimal sale = money(l.getUnitPriceMinor() * l.getQuantity());
            BigDecimal disc = money(l.getDiscountMinor());
            BigDecimal netSale = sale.subtract(disc);
            BigDecimal tax = money(l.getTaxMinor());
            BigDecimal lineTotal = money(l.getTotalMinor());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("internalCode", nz(l.getCode()));
            item.put("description", nz(l.getDescription()));
            item.put("itemType", l.getEtaItemCode() != null && l.getEtaItemCode().startsWith("EG-") ? "EGS" : "GS1");
            item.put("itemCode", nz(l.getEtaItemCode()));
            item.put("unitType", "EA");
            item.put("quantity", qty);
            item.put("unitPrice", unit);
            item.put("netSale", netSale);
            item.put("totalSale", sale);
            item.put("total", lineTotal);
            List<Object> discounts = new ArrayList<>();
            if (l.getDiscountMinor() > 0) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("amount", disc);
                d.put("description", "Discount");
                discounts.add(d);
            }
            item.put("commercialDiscountData", discounts);
            List<Object> taxes = new ArrayList<>();
            if (l.getTaxRatePercent() > 0) {
                Map<String, Object> t = new LinkedHashMap<>();
                t.put("taxType", "T1");
                t.put("amount", tax);
                t.put("subType", "V009");
                t.put("rate", BigDecimal.valueOf(l.getTaxRatePercent()).setScale(2, RoundingMode.UNNECESSARY));
                taxes.add(t);
            }
            item.put("taxableItems", taxes);
            items.add(item);
            totalSales = totalSales.add(sale);
            totalDiscount = totalDiscount.add(disc);
            net = net.add(netSale);
            vat = vat.add(tax);
            total = total.add(lineTotal);
        }
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("header", header);
        receipt.put("documentType", docType);
        receipt.put("seller", seller);
        receipt.put("buyer", buyer);
        receipt.put("itemData", items);
        receipt.put("totalSales", totalSales);
        receipt.put("totalCommercialDiscount", totalDiscount);
        receipt.put("totalItemsDiscount", money(0));
        receipt.put("extraReceiptDiscountData", List.of());
        receipt.put("netAmount", net);
        receipt.put("feesAmount", money(0));
        receipt.put("totalAmount", total);
        List<Object> taxTotals = new ArrayList<>();
        if (vat.signum() > 0) {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("taxType", "T1");
            t.put("amount", vat);
            taxTotals.add(t);
        }
        receipt.put("taxTotals", taxTotals);
        receipt.put("paymentMethod", "C");
        receipt.put("adjustment", money(0));
        header.put("uuid", EtaSerializer.sha256(EtaSerializer.serialize(receipt)));
        return receipt;
    }

    static BigDecimal money(long minor) { return BigDecimal.valueOf(minor, 2); }

    private static String nz(String s) { return s == null ? "" : s; }
}
