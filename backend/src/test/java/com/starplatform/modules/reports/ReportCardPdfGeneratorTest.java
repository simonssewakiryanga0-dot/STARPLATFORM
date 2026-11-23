package com.starplatform.modules.reports;

import com.starplatform.modules.reports.service.ReportCardPdfGenerator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReportCardPdfGeneratorTest {

    @Test
    void generatesValidNonEmptyPdfReportCard() {
        ReportCardPdfGenerator generator = new ReportCardPdfGenerator();
        byte[] pdf = generator.generatePdf(new ReportCardPdfGenerator.ReportCardData(
                "T & T Junior School",
                "Kampala, Uganda",
                "Together for Academic Excellence",
                "Nankinga Grace",
                "STU-2026-001",
                "P.5 A",
                "2026 - 2027",
                "Term 1",
                new BigDecimal("91.0"),
                "A",
                "Passed",
                List.of(
                        new ReportCardPdfGenerator.SubjectLine("Mathematics", new BigDecimal("96.00"), "A", "Excellent"),
                        new ReportCardPdfGenerator.SubjectLine("English", new BigDecimal("90.00"), "A", "Very Good")
                )
        ));

        assertThat(pdf).isNotEmpty();
        String header = new String(pdf, 0, 5, StandardCharsets.US_ASCII);
        assertThat(header).isEqualTo("%PDF-");
    }
}
