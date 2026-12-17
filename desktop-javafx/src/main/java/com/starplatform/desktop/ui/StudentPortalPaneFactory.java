package com.starplatform.desktop.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.starplatform.desktop.api.StarApiClient;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Strictly student-scoped JavaFX Desktop Portal.
 * Consumes ONLY /api/v1/portal/student/me* where student identity is derived
 * exclusively from the authenticated JWT principal on the backend.
 */
public class StudentPortalPaneFactory {

    private final StarApiClient api;
    private final String schoolName;
    private final Consumer<String> navigate;

    public StudentPortalPaneFactory(StarApiClient api, String schoolName, Consumer<String> navigate) {
        this.api = api;
        this.schoolName = (schoolName == null || schoolName.isBlank()) ? "Registered School" : schoolName;
        this.navigate = navigate;
    }

    public Node buildOverview() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading your Student Portal..."));
        UiComponents.runAsync(api::getStudentPortalOverview, data -> {
            JsonNode student = data.path("student");
            String fullName = (UiComponents.firstText(student, "firstName") + " " + UiComponents.firstText(student, "lastName")).trim();
            String admNo = UiComponents.firstText(student, "admissionNumber");

            List<JsonNode> enrollments = UiComponents.extractList(data.path("enrollments"));
            List<JsonNode> results = UiComponents.extractList(data.path("results"));
            JsonNode attendance = data.path("attendance");
            JsonNode finance = data.path("finance");
            JsonNode library = data.path("library");

            String curr = UiComponents.firstText(finance, "currencyCode");
            if ("-".equals(curr)) curr = "UGX";
            String attPct = UiComponents.firstText(attendance, "attendancePercentage");
            if ("-".equals(attPct)) attPct = "0";

            Button downloadReportBtn = new Button("📄 Download Report Card PDF");
            downloadReportBtn.getStyleClass().add("btn-primary");
            downloadReportBtn.setOnAction(e -> triggerOwnReportCardDownload(host, downloadReportBtn));

            HBox welcome = UiComponents.welcomeBanner(
                    "🎓",
                    "Welcome, " + fullName + "!",
                    schoolName + "  •  Admission No.: " + admNo + "  •  Status: " + UiComponents.firstText(student, "status"),
                    downloadReportBtn
            );

            HBox kpiRow = new HBox(14,
                    UiComponents.glossyKpiCard("📊", String.valueOf(results.size()), "Graded Subjects",
                            "View Results →", "kpi-blue", () -> navigate.accept("stu-results")),
                    UiComponents.glossyKpiCard("📋", attPct + "%", "Attendance Rate",
                            "Attendance Log →", "kpi-red", () -> navigate.accept("stu-attendance")),
                    UiComponents.glossyKpiCard("💰", UiComponents.formatMoney(finance.path("totalBalance"), curr), "Fee Balance",
                            "Invoices & Receipts →", "kpi-blue", () -> navigate.accept("stu-finance")),
                    UiComponents.glossyKpiCard("📖", String.valueOf(library.path("activeLoansCount").asLong(0)), "Active Book Loans",
                            "My Library →", "kpi-red", () -> navigate.accept("stu-library"))
            );

            TableView<JsonNode> enrollTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Academic Year", n -> UiComponents.firstText(n, "yearName"), 120),
                    new UiComponents.ColumnSpec("Class", n -> UiComponents.firstText(n, "unitName") + " (" + UiComponents.firstText(n, "unitCode") + ")", 180),
                    new UiComponents.ColumnSpec("Stream", n -> UiComponents.firstText(n, "streamName"), 90),
                    new UiComponents.ColumnSpec("Roll No.", n -> UiComponents.firstText(n, "rollNumber"), 95),
                    new UiComponents.ColumnSpec("Enrolled Date", n -> UiComponents.firstText(n, "enrollmentDate"), 115),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "enrollmentStatus"), 95)
            ), enrollments, "No class enrollments recorded yet.");

            VBox page = new VBox(16,
                    welcome,
                    kpiRow,
                    UiComponents.glassCard("🏛️ My Class Enrollments (" + enrollments.size() + ")", enrollTable)
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load Student Portal", ex)));
        return host;
    }

    public Node buildResultsView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading your academic results..."));
        UiComponents.runAsync(api::getStudentPortalOverview, data -> {
            List<JsonNode> results = UiComponents.extractList(data.path("results"));

            Button pdfBtn = new Button("📄 Download Official PDF Report Card");
            pdfBtn.getStyleClass().add("btn-gold");
            pdfBtn.setOnAction(e -> triggerOwnReportCardDownload(host, pdfBtn));

            HBox hero = UiComponents.heroBanner(
                    "My Results & Report Cards (" + results.size() + ")",
                    "View your official grades, scores, remarks, and download your stamped PDF Report Card.",
                    pdfBtn
            );

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subjectName") + " [" + UiComponents.firstText(n, "subjectCode") + "]", 170),
                    new UiComponents.ColumnSpec("Term / Period", n -> UiComponents.firstText(n, "periodName"), 115),
                    new UiComponents.ColumnSpec("Class", n -> UiComponents.firstText(n, "className"), 105),
                    new UiComponents.ColumnSpec("Total Score", n -> UiComponents.firstText(n, "totalScore"), 85),
                    new UiComponents.ColumnSpec("Grade", n -> UiComponents.firstText(n, "gradeLabel"), 70),
                    new UiComponents.ColumnSpec("Points", n -> UiComponents.firstText(n, "gradePoints"), 70),
                    new UiComponents.ColumnSpec("Result", n -> UiComponents.firstText(n, "passStatus"), 80),
                    new UiComponents.ColumnSpec("Remarks", n -> UiComponents.firstText(n, "remarks"), 160)
            ), results, "No calculated results have been published for your account yet.");

            VBox page = new VBox(16, hero, UiComponents.glassCard("📊 Calculated Subject Results", table));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load results", ex)));
        return host;
    }

    public Node buildAttendanceView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading your attendance history..."));
        UiComponents.runAsync(api::getStudentPortalOverview, data -> {
            JsonNode att = data.path("attendance");
            List<JsonNode> records = UiComponents.extractList(att.path("records"));

            HBox kpis = new HBox(12,
                    UiComponents.miniStat("📅", String.valueOf(att.path("totalSessions").asLong(0)), "Total Sessions"),
                    UiComponents.miniStat("✅", String.valueOf(att.path("presentCount").asLong(0)), "Present"),
                    UiComponents.miniStat("❌", String.valueOf(att.path("absentCount").asLong(0)), "Absent"),
                    UiComponents.miniStat("⏰", String.valueOf(att.path("lateCount").asLong(0)), "Late"),
                    UiComponents.miniStat("📝", String.valueOf(att.path("excusedCount").asLong(0)), "Excused"),
                    UiComponents.miniStat("📈", UiComponents.firstText(att, "attendancePercentage") + "%", "Rate")
            );

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Date", n -> UiComponents.firstText(n, "sessionDate"), 110),
                    new UiComponents.ColumnSpec("Class", n -> UiComponents.firstText(n, "className"), 130),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subjectName"), 145),
                    new UiComponents.ColumnSpec("Type", n -> UiComponents.firstText(n, "sessionType"), 95),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 95),
                    new UiComponents.ColumnSpec("Remarks", n -> UiComponents.firstText(n, "remarks"), 170)
            ), records, "No attendance records recorded yet.");

            VBox page = new VBox(16,
                    UiComponents.heroBanner("My Attendance History", "Track your presence, punctuality, and attendance rate across all terms."),
                    UiComponents.glassCard("📋 Attendance Summary", kpis),
                    UiComponents.glassCard("🕒 Session Log (" + records.size() + ")", table)
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load attendance history", ex)));
        return host;
    }

    public Node buildFinanceView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading your fee invoices & receipts..."));
        UiComponents.runAsync(api::getStudentPortalOverview, data -> {
            JsonNode fin = data.path("finance");
            String curr = UiComponents.firstText(fin, "currencyCode");
            if ("-".equals(curr)) curr = "UGX";
            List<JsonNode> invoices = UiComponents.extractList(fin.path("invoices"));
            List<JsonNode> payments = UiComponents.extractList(fin.path("payments"));

            HBox kpis = new HBox(14,
                    UiComponents.glossyKpiCard("🧾", UiComponents.formatMoney(fin.path("totalBilled"), curr), "Total Billed", null, "kpi-blue", null),
                    UiComponents.glossyKpiCard("💵", UiComponents.formatMoney(fin.path("totalPaid"), curr), "Total Paid", null, "kpi-green", null),
                    UiComponents.glossyKpiCard("🏦", UiComponents.formatMoney(fin.path("totalBalance"), curr), "Outstanding Balance", null, "kpi-red", null)
            );

            TableView<JsonNode> invoiceTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Invoice No.", n -> UiComponents.firstText(n, "invoiceNumber"), 130),
                    new UiComponents.ColumnSpec("Category", n -> UiComponents.firstText(n, "feeCategory"), 135),
                    new UiComponents.ColumnSpec("Total", n -> UiComponents.formatMoney(n.path("totalAmount"), UiComponents.firstText(n, "currencyCode")), 115),
                    new UiComponents.ColumnSpec("Paid", n -> UiComponents.formatMoney(n.path("amountPaid"), UiComponents.firstText(n, "currencyCode")), 115),
                    new UiComponents.ColumnSpec("Balance", n -> UiComponents.formatMoney(n.path("balance"), UiComponents.firstText(n, "currencyCode")), 115),
                    new UiComponents.ColumnSpec("Due Date", n -> UiComponents.firstText(n, "dueDate"), 100),
                    new UiComponents.ColumnSpec("Status", n -> n.path("overdue").asBoolean(false) ? UiComponents.firstText(n, "status") + " (OVERDUE)" : UiComponents.firstText(n, "status"), 115)
            ), invoices, "No fee invoices issued for your account yet.");

            TableView<JsonNode> paymentTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Receipt No.", n -> UiComponents.firstText(n, "receiptNumber"), 130),
                    new UiComponents.ColumnSpec("Invoice", n -> UiComponents.firstText(n, "invoiceNumber"), 125),
                    new UiComponents.ColumnSpec("Amount Paid", n -> UiComponents.formatMoney(n.path("amountPaid"), UiComponents.firstText(n, "currencyCode")), 120),
                    new UiComponents.ColumnSpec("Method", n -> UiComponents.firstText(n, "paymentMethod"), 110),
                    new UiComponents.ColumnSpec("Date", n -> UiComponents.firstText(n, "paymentDate"), 100),
                    new UiComponents.ColumnSpec("Notes", n -> UiComponents.firstText(n, "notes"), 150)
            ), payments, "No fee payments recorded yet.");

            Button receiptBtn = new Button("📄 Download Selected Payment Receipt PDF");
            receiptBtn.getStyleClass().add("btn-primary");
            receiptBtn.setOnAction(e -> {
                JsonNode sel = paymentTable.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a Payment", "Please click a payment row in the table first.");
                    return;
                }
                String paymentId = UiComponents.firstText(sel, "id");
                receiptBtn.setDisable(true);
                UiComponents.runAsync(() -> api.downloadOwnPaymentReceiptPdf(paymentId), doc -> {
                    receiptBtn.setDisable(false);
                    UiComponents.savePdfWithChooser(host.getScene() != null ? host.getScene().getWindow() : null,
                            doc.bytes(), doc.filename());
                }, err -> {
                    receiptBtn.setDisable(false);
                    UiComponents.showError("Receipt Download Failed", err.getMessage());
                });
            });

            HBox payBar = new HBox(10, receiptBtn);
            payBar.setAlignment(Pos.CENTER_RIGHT);

            // Stage 1: Pay Fees Now (UGX) Form directly alongside invoices
            List<JsonNode> payableInvoices = invoices.stream()
                    .filter(inv -> !"PAID".equalsIgnoreCase(inv.path("status").asText())
                            && !"CANCELLED".equalsIgnoreCase(inv.path("status").asText())
                            && inv.path("balance").asDouble(0) > 0)
                    .toList();
            Map<String, JsonNode> invByLabel = new LinkedHashMap<>();
            for (JsonNode inv : payableInvoices) {
                String lbl = UiComponents.firstText(inv, "invoiceNumber") + " — "
                        + UiComponents.firstText(inv, "feeCategory") + " (Bal: "
                        + UiComponents.formatMoney(inv.path("balance"), curr) + ")";
                invByLabel.put(lbl, inv);
            }
            ComboBox<String> invSelect = new ComboBox<>(FXCollections.observableArrayList(invByLabel.keySet()));
            invSelect.setMaxWidth(Double.MAX_VALUE);
            TextField amountField = new TextField();
            amountField.setPromptText("Amount in UGX");
            ComboBox<String> methodBox = new ComboBox<>(FXCollections.observableArrayList(
                    "MOBILE_MONEY", "BANK_TRANSFER", "ONLINE", "CASH"));
            methodBox.setValue("MOBILE_MONEY");
            methodBox.setMaxWidth(Double.MAX_VALUE);
            TextField phoneField = new TextField();
            phoneField.setPromptText("+256 772 000 000");
            TextField notesField = new TextField();
            notesField.setPromptText("Optional notes");
            Label payFeedback = new Label();
            payFeedback.setWrapText(true);

            final String[] idempKey = {"dskstu-" + UUID.randomUUID()};
            if (!invByLabel.isEmpty()) {
                String firstKey = invByLabel.keySet().iterator().next();
                invSelect.setValue(firstKey);
                amountField.setText(String.valueOf(Math.round(invByLabel.get(firstKey).path("balance").asDouble(0))));
            }
            invSelect.setOnAction(ev -> {
                idempKey[0] = "dskstu-" + UUID.randomUUID();
                JsonNode chosen = invByLabel.get(invSelect.getValue());
                if (chosen != null) {
                    amountField.setText(String.valueOf(Math.round(chosen.path("balance").asDouble(0))));
                }
            });

            Button payNowBtn = new Button("💳 Pay Fees Now (UGX)");
            payNowBtn.getStyleClass().add("btn-primary");
            payNowBtn.setDisable(payableInvoices.isEmpty());
            payNowBtn.setOnAction(ev -> {
                JsonNode chosen = invByLabel.get(invSelect.getValue());
                if (chosen == null) {
                    payFeedback.getStyleClass().setAll("error-label");
                    payFeedback.setText("No unpaid invoice selected.");
                    return;
                }
                double amt;
                try {
                    amt = Double.parseDouble(amountField.getText().replace(",", "").trim());
                } catch (NumberFormatException nfe) {
                    payFeedback.getStyleClass().setAll("error-label");
                    payFeedback.setText("Enter a valid numeric UGX amount.");
                    return;
                }
                if (amt < 1) {
                    payFeedback.getStyleClass().setAll("error-label");
                    payFeedback.setText("Amount must be at least 1 UGX.");
                    return;
                }
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("invoiceId", UiComponents.firstText(chosen, "id"));
                payload.put("amount", amt);
                payload.put("paymentMethod", methodBox.getValue());
                if (!phoneField.getText().isBlank()) payload.put("payerPhone", phoneField.getText().trim());
                if (!notesField.getText().isBlank()) payload.put("notes", notesField.getText().trim());
                payload.put("idempotencyKey", idempKey[0]);

                payNowBtn.setDisable(true);
                UiComponents.runAsync(() -> api.submitStudentPayment(payload), res -> {
                    payNowBtn.setDisable(false);
                    idempKey[0] = "dskstu-" + UUID.randomUUID();
                    UiComponents.showInfo("Payment Recorded",
                            "Fee payment recorded! Receipt: " + UiComponents.firstText(res, "receiptNumber"));
                    navigate.accept("stu-finance");
                }, err -> {
                    payNowBtn.setDisable(false);
                    payFeedback.getStyleClass().setAll("error-label");
                    payFeedback.setText(err.getMessage());
                });
            });

            VBox invoicesCard = UiComponents.glassCard("🧾 Fee Invoices (" + invoices.size() + ")", invoiceTable);
            HBox.setHgrow(invoicesCard, Priority.ALWAYS);
            VBox payNowCard = UiComponents.glassCard("💳 Pay Fees Now (UGX)", new VBox(8,
                    UiComponents.formField("Unpaid Invoice *", invSelect),
                    UiComponents.formField("Amount (UGX) *", amountField),
                    UiComponents.formField("Payment Method *", methodBox),
                    UiComponents.formField("Payer Phone", phoneField),
                    UiComponents.formField("Notes", notesField),
                    payFeedback,
                    payNowBtn
            ));
            payNowCard.setMinWidth(310);

            VBox page = new VBox(16,
                    UiComponents.heroBanner("My Fees & Receipts (" + curr + ")", "Track your tuition invoices, submit UGX fee payments, and download official PDF receipts."),
                    kpis,
                    new HBox(14, invoicesCard, payNowCard),
                    UiComponents.glassCard("💳 Payment History (" + payments.size() + ")", new VBox(10, payBar, paymentTable))
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load finance details", ex)));
        return host;
    }

    public Node buildLibraryView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading your library loans & catalog..."));
        UiComponents.runAsync(api::getStudentPortalOverview, data -> {
            JsonNode lib = data.path("library");
            List<JsonNode> borrowings = UiComponents.extractList(lib.path("borrowings"));
            List<JsonNode> catalog = UiComponents.extractList(lib.path("catalog"));

            HBox kpis = new HBox(14,
                    UiComponents.glossyKpiCard("📖", String.valueOf(lib.path("activeLoansCount").asLong(0)), "Active Loans", null, "kpi-blue", null),
                    UiComponents.glossyKpiCard("⚠️", String.valueOf(lib.path("overdueLoansCount").asLong(0)), "Overdue Items", null, "kpi-red", null),
                    UiComponents.glossyKpiCard("💰", UiComponents.formatMoney(lib.path("totalFinesUgx"), "UGX"), "Total Fines", null, "kpi-amber", null)
            );

            TableView<JsonNode> loansTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Title", n -> UiComponents.firstText(n, "resourceTitle"), 185),
                    new UiComponents.ColumnSpec("Author", n -> UiComponents.firstText(n, "author"), 130),
                    new UiComponents.ColumnSpec("Issued", n -> UiComponents.firstText(n, "issueDate"), 100),
                    new UiComponents.ColumnSpec("Due Date", n -> UiComponents.firstText(n, "dueDate"), 100),
                    new UiComponents.ColumnSpec("Fine", n -> UiComponents.formatMoney(n.path("fineAmount"), "UGX"), 95),
                    new UiComponents.ColumnSpec("Status", n -> n.path("overdue").asBoolean(false)
                            ? UiComponents.firstText(n, "status") + " (" + n.path("overdueDays").asLong(0) + "d overdue)"
                            : UiComponents.firstText(n, "status"), 135)
            ), borrowings, "You have not borrowed any library books yet.");

            TableView<JsonNode> catalogTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Title", n -> UiComponents.firstText(n, "title"), 190),
                    new UiComponents.ColumnSpec("Author", n -> UiComponents.firstText(n, "author"), 135),
                    new UiComponents.ColumnSpec("Type", n -> UiComponents.firstText(n, "resourceType"), 95),
                    new UiComponents.ColumnSpec("Available", n -> UiComponents.firstText(n, "availableCopies") + " / " + UiComponents.firstText(n, "totalCopies"), 90),
                    new UiComponents.ColumnSpec("Shelf", n -> UiComponents.firstText(n, "shelfLocation"), 100)
            ), catalog, "No catalog resources available yet.");

            VBox page = new VBox(16,
                    UiComponents.heroBanner("My Library & Reading Catalog", "Monitor your borrowed books, due dates, fines, and available school resources."),
                    kpis,
                    UiComponents.glassCard("📚 My Borrowed Books (" + borrowings.size() + ")", loansTable),
                    UiComponents.glassCard("📖 School Library Catalog (" + catalog.size() + ")", catalogTable)
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load library records", ex)));
        return host;
    }

    private void triggerOwnReportCardDownload(StackPane host, Button btn) {
        btn.setDisable(true);
        UiComponents.runAsync(() -> api.downloadOwnReportCardPdf(null, null), doc -> {
            btn.setDisable(false);
            UiComponents.savePdfWithChooser(host.getScene() != null ? host.getScene().getWindow() : null,
                    doc.bytes(), doc.filename());
        }, err -> {
            btn.setDisable(false);
            UiComponents.showError("Report Card Download Failed", err.getMessage());
        });
    }

    private Node errorCard(String title, Throwable ex) {
        Label msg = new Label(ex.getMessage() != null ? ex.getMessage() : "Unexpected error communicating with backend.");
        msg.getStyleClass().add("error-label");
        msg.setWrapText(true);
        Button retry = new Button("Retry");
        retry.getStyleClass().add("btn-primary");
        retry.setOnAction(e -> navigate.accept("stu-overview"));
        return UiComponents.glassCard("⚠️ " + title, new VBox(10, msg, retry));
    }
}
