package com.starplatform.modules.subscriptions.service;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Generates official STAR PLATFORM Subscription Payment Receipts (PDF) for
 * Schools paying STAR PLATFORM for platform plans and renewals.
 */
@Service
public class SubscriptionReceiptPdfGenerator {

    private static final Color ROYAL_BLUE = new Color(13, 71, 161);
    private static final Color STAR_RED = new Color(211, 47, 47);
    private static final Color LIGHT_BLUE = new Color(227, 242, 253);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
            .withZone(ZoneOffset.UTC);

    public record SubscriptionReceiptData(
            String receiptNumber,
            String institutionName,
            String institutionCode,
            String planName,
            String planCode,
            String billingInterval,
            BigDecimal amountUgx,
            String currencyCode,
            String paymentMethod,
            String payerPhone,
            String providerReference,
            String paymentStatus,
            Instant paidAt,
            Instant subscriptionEndsAt
    ) {
    }

    public byte[] generatePdf(SubscriptionReceiptData data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A5, 28, 28, 24, 24);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font brandFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, ROYAL_BLUE);
            Font sloganFont = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 9, STAR_RED);
            Font bannerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, Color.WHITE);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.DARK_GRAY);
            Font valueFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);
            Font footerFont = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.GRAY);

            Paragraph title = new Paragraph("STAR PLATFORM", brandFont);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);

            Paragraph slogan = new Paragraph("Learn • Manage • Excel — Multi-School Management Platform", sloganFont);
            slogan.setAlignment(Element.ALIGN_CENTER);
            slogan.setSpacingAfter(8f);
            doc.add(slogan);

            PdfPTable banner = new PdfPTable(1);
            banner.setWidthPercentage(100);
            PdfPCell c = new PdfPCell(new Phrase("OFFICIAL SUBSCRIPTION PAYMENT RECEIPT", bannerFont));
            c.setBackgroundColor(ROYAL_BLUE);
            c.setHorizontalAlignment(Element.ALIGN_CENTER);
            c.setPadding(7f);
            c.setBorder(PdfPCell.NO_BORDER);
            banner.addCell(c);
            banner.setSpacingAfter(10f);
            doc.add(banner);

            String currency = (data.currencyCode() == null || data.currencyCode().isBlank()) ? "UGX" : data.currencyCode().trim();
            PdfPTable details = new PdfPTable(new float[]{1.9f, 2.5f});
            details.setWidthPercentage(100);
            addRow(details, "Receipt Number:", data.receiptNumber(), labelFont, valueFont);
            addRow(details, "School / Client:", data.institutionName() + " (" + data.institutionCode() + ")", labelFont, valueFont);
            addRow(details, "Subscription Plan:", data.planName() + " [" + data.planCode() + "]", labelFont, valueFont);
            addRow(details, "Billing Cycle:", data.billingInterval(), labelFont, valueFont);
            addRow(details, "Amount Paid:", currency + " " + String.format("%,.0f", data.amountUgx()), labelFont, valueFont);
            addRow(details, "Payment Method:", data.paymentMethod().replace('_', ' '), labelFont, valueFont);
            if (data.payerPhone() != null && !data.payerPhone().isBlank()) {
                addRow(details, "Payer Phone:", data.payerPhone(), labelFont, valueFont);
            }
            if (data.providerReference() != null && !data.providerReference().isBlank()) {
                addRow(details, "Reference:", data.providerReference(), labelFont, valueFont);
            }
            addRow(details, "Payment Status:", data.paymentStatus(), labelFont, valueFont);
            addRow(details, "Paid On:", data.paidAt() != null ? DATE_FMT.format(data.paidAt()) : "-", labelFont, valueFont);
            addRow(details, "Active Until:", data.subscriptionEndsAt() != null ? DATE_FMT.format(data.subscriptionEndsAt()) : "Unlimited", labelFont, valueFont);
            doc.add(details);

            Paragraph footer = new Paragraph(
                    "\nThank you for partnering with STAR PLATFORM. This is an official computer-generated subscription receipt.",
                    footerFont
            );
            footer.setAlignment(Element.ALIGN_CENTER);
            doc.add(footer);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate STAR PLATFORM subscription receipt PDF", ex);
        }
    }

    private void addRow(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell l = new PdfPCell(new Phrase(label, labelFont));
        l.setBackgroundColor(LIGHT_BLUE);
        l.setPadding(6f);
        PdfPCell v = new PdfPCell(new Phrase(value != null ? value : "-", valueFont));
        v.setPadding(6f);
        table.addCell(l);
        table.addCell(v);
    }
}
