package com.starplatform.modules.finance.service;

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
import java.time.LocalDate;

/**
 * Generates official PDF Fee Payment Receipts matching the approved
 * Manage Fees & Record Payment mockup.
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
            LocalDate paymentDate
    ) {
    }

    public byte[] generatePdf(ReceiptData data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A5, 28, 28, 28, 28);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, ROYAL_BLUE);
            Font bannerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, Color.WHITE);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.DARK_GRAY);
            Font valueFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);

            Paragraph title = new Paragraph(data.schoolName(), headerFont);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);

            if (data.schoolLocation() != null) {
                Paragraph loc = new Paragraph(data.schoolLocation(), valueFont);
                loc.setAlignment(Element.ALIGN_CENTER);
                loc.setSpacingAfter(8f);
                doc.add(loc);
            }

            PdfPTable banner = new PdfPTable(1);
            banner.setWidthPercentage(100);
            PdfPCell c = new PdfPCell(new Phrase("FEE PAYMENT RECEIPT", bannerFont));
            c.setBackgroundColor(ROYAL_BLUE);
            c.setHorizontalAlignment(Element.ALIGN_CENTER);
            c.setPadding(7f);
            c.setBorder(PdfPCell.NO_BORDER);
            banner.addCell(c);
            banner.setSpacingAfter(10f);
            doc.add(banner);

            PdfPTable details = new PdfPTable(new float[]{1.8f, 2.5f});
            details.setWidthPercentage(100);
            addRow(details, "Receipt No.:", data.receiptNumber(), labelFont, valueFont);
            addRow(details, "Student Name:", data.studentName(), labelFont, valueFont);
            addRow(details, "Admission No.:", data.admissionNumber(), labelFont, valueFont);
            addRow(details, "Fee Category:", data.feeCategory(), labelFont, valueFont);
            addRow(details, "Amount Paid:", data.currencyCode() + " " + data.amountPaid().toPlainString(), labelFont, valueFont);
            addRow(details, "Balance Remaining:", data.currencyCode() + " " + data.remainingBalance().toPlainString(), labelFont, valueFont);
            addRow(details, "Payment Method:", data.paymentMethod(), labelFont, valueFont);
            addRow(details, "Payment Date:", String.valueOf(data.paymentDate()), labelFont, valueFont);
            doc.add(details);

            Paragraph thanks = new Paragraph("Thank you for your payment! — Powered by STAR PLATFORM",
                    FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 9, ROYAL_BLUE));
            thanks.setAlignment(Element.ALIGN_CENTER);
            thanks.setSpacingBefore(14f);
            doc.add(thanks);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate fee payment receipt PDF", ex);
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
