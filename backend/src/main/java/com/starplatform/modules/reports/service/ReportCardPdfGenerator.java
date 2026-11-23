package com.starplatform.modules.reports.service;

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
import java.util.List;

/**
 * Generates official STAR PLATFORM PDF Student Report Cards using OpenPDF,
 * matching the approved Generate Report Cards UI mockup (Royal Blue header,
 * school branding, subject scores/grades/remarks table, average & status).
 */
@Service
public class ReportCardPdfGenerator {

    private static final Color ROYAL_BLUE = new Color(13, 71, 161);
    private static final Color LIGHT_BLUE_BG = new Color(227, 242, 253);
    private static final Color STAR_RED = new Color(213, 0, 0);

    public record SubjectLine(
            String subjectName,
            BigDecimal totalScore,
            String gradeLabel,
            String remarks
    ) {
    }

    public record ReportCardData(
            String schoolName,
            String schoolLocation,
            String schoolMotto,
            String studentName,
            String admissionNumber,
            String className,
            String academicYear,
            String termName,
            BigDecimal averageScore,
            String overallGrade,
            String passStatus,
            List<SubjectLine> subjects
    ) {
    }

    public byte[] generatePdf(ReportCardData data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font schoolFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, ROYAL_BLUE);
            Font mottoFont = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 10, STAR_RED);
            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, Color.WHITE);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.DARK_GRAY);
            Font valueFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);
            Font tableHeaderFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.WHITE);

            Paragraph schoolTitle = new Paragraph(data.schoolName(), schoolFont);
            schoolTitle.setAlignment(Element.ALIGN_CENTER);
            doc.add(schoolTitle);

            if (data.schoolLocation() != null) {
                Paragraph loc = new Paragraph(data.schoolLocation(), valueFont);
                loc.setAlignment(Element.ALIGN_CENTER);
                doc.add(loc);
            }
            if (data.schoolMotto() != null) {
                Paragraph motto = new Paragraph("\"" + data.schoolMotto() + "\"", mottoFont);
                motto.setAlignment(Element.ALIGN_CENTER);
                motto.setSpacingAfter(10f);
                doc.add(motto);
            }

            // Royal Blue Banner
            PdfPTable banner = new PdfPTable(1);
            banner.setWidthPercentage(100);
            PdfPCell bannerCell = new PdfPCell(new Phrase("STUDENT REPORT CARD", titleFont));
            bannerCell.setBackgroundColor(ROYAL_BLUE);
            bannerCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            bannerCell.setPadding(8f);
            bannerCell.setBorder(PdfPCell.NO_BORDER);
            banner.addCell(bannerCell);
            banner.setSpacingAfter(10f);
            doc.add(banner);

            // Student metadata table
            PdfPTable meta = new PdfPTable(4);
            meta.setWidthPercentage(100);
            meta.setSpacingAfter(12f);
            addMetaPair(meta, "Student Name:", data.studentName(), labelFont, valueFont);
            addMetaPair(meta, "Term:", data.termName(), labelFont, valueFont);
            addMetaPair(meta, "Admission No.:", data.admissionNumber(), labelFont, valueFont);
            addMetaPair(meta, "Academic Year:", data.academicYear(), labelFont, valueFont);
            addMetaPair(meta, "Class:", data.className(), labelFont, valueFont);
            addMetaPair(meta, "Status:", data.passStatus(), labelFont, valueFont);
            doc.add(meta);

            // Subject results table
            PdfPTable table = new PdfPTable(new float[]{3.2f, 1.4f, 1.2f, 2.2f});
            table.setWidthPercentage(100);
            for (String col : List.of("Subject", "Total (%)", "Grade", "Remarks")) {
                PdfPCell header = new PdfPCell(new Phrase(col, tableHeaderFont));
                header.setBackgroundColor(ROYAL_BLUE);
                header.setPadding(6f);
                table.addCell(header);
            }
            for (SubjectLine line : data.subjects()) {
                table.addCell(cell(line.subjectName(), valueFont));
                table.addCell(cell(line.totalScore().toPlainString(), valueFont));
                table.addCell(cell(line.gradeLabel(), labelFont));
                table.addCell(cell(line.remarks() != null ? line.remarks() : "-", valueFont));
            }
            table.setSpacingAfter(14f);
            doc.add(table);

            // Summary footer bar
            PdfPTable summary = new PdfPTable(3);
            summary.setWidthPercentage(100);
            summary.addCell(summaryCell("Average: " + data.averageScore() + "%", labelFont));
            summary.addCell(summaryCell("Overall Grade: " + data.overallGrade(), labelFont));
            summary.addCell(summaryCell("Result: " + data.passStatus(), labelFont));
            doc.add(summary);

            Paragraph footer = new Paragraph("Generated securely by STAR PLATFORM — Learn • Manage • Excel",
                    FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.GRAY));
            footer.setAlignment(Element.ALIGN_CENTER);
            footer.setSpacingBefore(20f);
            doc.add(footer);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate report card PDF", ex);
        }
    }

    private void addMetaPair(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell l = new PdfPCell(new Phrase(label, labelFont));
        l.setBackgroundColor(LIGHT_BLUE_BG);
        l.setPadding(5f);
        PdfPCell v = new PdfPCell(new Phrase(value != null ? value : "-", valueFont));
        v.setPadding(5f);
        table.addCell(l);
        table.addCell(v);
    }

    private PdfPCell cell(String text, Font font) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setPadding(6f);
        return c;
    }

    private PdfPCell summaryCell(String text, Font font) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBackgroundColor(LIGHT_BLUE_BG);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setPadding(8f);
        return c;
    }
}
