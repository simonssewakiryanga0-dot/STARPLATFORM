package com.starplatform.modules.finance.service;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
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
import java.time.LocalDate;

/**
 * Generates official PDF Fee Payment Receipts branded with the school's name,
 * uploaded logo, brand color, invoice reference, student details, and balance.
 */
@Service
public class FeeReceiptPdfGenerator {

    private static final Color ROYAL_BLUE = new Color(13, 71, 161);
    private static final Color LIGHT_BLUE = new Color(227, 242, 253);

    public record ReceiptData(
            String schoolName,
            String schoolLocation,
            String receiptNumber,
            String studentName,
            String admissionNumber,
            String feeCategory,
            BigDecimal amountPaid,
            BigDecimal remainingBalance,
            String currencyCode,
            String paymentMethod,
            LocalDate paymentDate,
            String invoiceNumber,
            String providerReference,
            byte[] schoolLogoBytes,
            String primaryColorHex
    ) {
        public ReceiptData(
                String schoolName,
                String schoolLocation,
                String receiptNumber,
                String studentName,
                String admissionNumber,
                String feeCategory,
                BigDecimal amountPaid,
                BigDecimal remainingBalance,
                String currencyCode,
                String paymentMethod,
                LocalDate paymentDate
        ) {
            this(schoolName, schoolLocation, receiptNumber, studentName, admissionNumber,
                    feeCategory, amountPaid, remainingBalance, currencyCode, paymentMethod,
                    paymentDate, null, null, null, null);
        }
    }

    public byte[] generatePdf(ReceiptData data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A5, 28, 28, 24, 24);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();

            Color brandColor = parseBrandColor(data.primaryColorHex());
            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, brandColor);
            Font bannerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, Color.WHITE);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.DARK_GRAY);
            Font valueFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);

            if (data.schoolLogoBytes() != null && data.schoolLogoBytes().length > 0) {
                try {
                    Image logo = Image.getInstance(data.schoolLogoBytes());
                    logo.scaleToFit(54f, 54f);
                    logo.setAlignment(Element.ALIGN_CENTER);
                    logo.setSpacingAfter(4f);
                    doc.add(logo);
                } catch (Exception ignored) {
                    // Unsupported image format (e.g. WebP) falls back cleanly to text header
                }
            }

            Paragraph title = new Paragraph(data.schoolName(), headerFont);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);

            if (data.schoolLocation() != null && !data.schoolLocation().isBlank()) {
                Paragraph loc = new Paragraph(data.schoolLocation(), valueFont);
                loc.setAlignment(Element.ALIGN_CENTER);
                loc.setSpacingAfter(8f);
                doc.add(loc);
            }

            PdfPTable banner = new PdfPTable(1);
            banner.setWidthPercentage(100);
            PdfPCell c = new PdfPCell(new Phrase("OFFICIAL FEE PAYMENT RECEIPT", bannerFont));
            c.setBackgroundColor(brandColor);
            c.setHorizontalAlignment(Element.ALIGN_CENTER);
            c.setPadding(7f);
            c.setBorder(PdfPCell.NO_BORDER);
            banner.addCell(c);
            banner.setSpacingAfter(10f);
            doc.add(banner);

            PdfPTable details = new PdfPTable(new float[]{1.8f, 2.5f});
            details.setWidthPercentage(100);
            addRow(details, "Receipt No.:", data.receiptNumber(), labelFont, valueFont);
            if (data.invoiceNumber() != null && !data.invoiceNumber().isBlank()) {
                addRow(details, "Invoice Ref.:", data.invoiceNumber(), labelFont, valueFont);
            }
            addRow(details, "Student Name:", data.studentName(), labelFont, valueFont);
            addRow(details, "Admission No.:", data.admissionNumber(), labelFont, valueFont);
            addRow(details, "Fee Category:", data.feeCategory(), labelFont, valueFont);
            addRow(details, "Amount Paid:", data.currencyCode() + " " + data.amountPaid().toPlainString(), labelFont, valueFont);
            addRow(details, "Balance Remaining:", data.currencyCode() + " " + data.remainingBalance().toPlainString(), labelFont, valueFont);
            addRow(details, "Payment Method:", data.paymentMethod(), labelFont, valueFont);
            if (data.providerReference() != null && !data.providerReference().isBlank()) {
                addRow(details, "Provider Ref.:", data.providerReference(), labelFont, valueFont);
            }
            addRow(details, "Payment Date:", String.valueOf(data.paymentDate()), labelFont, valueFont);
            doc.add(details);

            Paragraph thanks = new Paragraph("Thank you for your payment! — Powered by STAR PLATFORM",
                    FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 9, brandColor));
            thanks.setAlignment(Element.ALIGN_CENTER);
            thanks.setSpacingBefore(14f);
            doc.add(thanks);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate fee payment receipt PDF", ex);
        }
    }

    private static Color parseBrandColor(String hex) {
        if (hex != null && hex.matches("^#[0-9A-Fa-f]{6}$")) {
            try {
                return Color.decode(hex);
            } catch (NumberFormatException ignored) {
                return ROYAL_BLUE;
            }
        }
        return ROYAL_BLUE;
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
