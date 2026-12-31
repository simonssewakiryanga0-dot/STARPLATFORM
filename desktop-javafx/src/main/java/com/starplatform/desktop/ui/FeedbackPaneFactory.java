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
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JavaFX Desktop views for the direct User-to-Super-Admin Feedback System.
 * - buildUserFeedbackView(): Available to School Admin, Teacher, Student, Parent & Accountant
 * - buildSuperAdminFeedbackInbox(): Available strictly to SUPER_ADMIN
 */
public class FeedbackPaneFactory {

    private static final List<String> CATEGORIES = List.of(
            "SUGGESTION", "FEATURE_REQUEST", "BUG", "COMPLAINT", "PRAISE", "OTHER"
    );

    private static final List<String> STATUSES = List.of(
            "NEW", "REVIEWED", "PLANNED", "RESOLVED", "DISMISSED"
    );

    private final StarApiClient api;

    public FeedbackPaneFactory(StarApiClient api) {
        this.api = api;
    }

    public Node buildUserFeedbackView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading your feedback history..."));
        loadUserFeedbackInto(host);
        return host;
    }

    private void loadUserFeedbackInto(StackPane host) {
        UiComponents.runAsync(() -> UiComponents.extractList(api.listMyFeedback()), items -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Feedback to Super Admin",
                    "Share suggestions, bug reports, feature requests, or ratings directly and privately with the STAR PLATFORM Super Admin."
            ));

            ComboBox<String> categoryBox = new ComboBox<>(FXCollections.observableArrayList(CATEGORIES));
            categoryBox.setValue("SUGGESTION");
            categoryBox.setMaxWidth(Double.MAX_VALUE);

            ComboBox<String> ratingBox = new ComboBox<>(FXCollections.observableArrayList(
                    "No rating", "5 - Excellent", "4 - Very Good", "3 - Good", "2 - Fair", "1 - Poor"
            ));
            ratingBox.setValue("5 - Excellent");
            ratingBox.setMaxWidth(Double.MAX_VALUE);

            TextField subjectField = new TextField();
            subjectField.setPromptText("Short summary (e.g. Love the new report card layout)");

            TextArea messageArea = new TextArea();
            messageArea.setPrefRowCount(4);
            messageArea.setPromptText("Describe your suggestion, issue, or experience in detail...");

            Label feedbackMsg = new Label();
            feedbackMsg.setWrapText(true);

            Button sendBtn = new Button("📤 Send Feedback to Super Admin");
            sendBtn.getStyleClass().add("btn-primary");
            sendBtn.setOnAction(e -> {
                String subject = subjectField.getText().trim();
                String message = messageArea.getText().trim();
                if (subject.isEmpty() || message.isEmpty()) {
                    feedbackMsg.getStyleClass().setAll("error-label");
                    feedbackMsg.setText("Subject and message are required.");
                    return;
                }
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("category", categoryBox.getValue());
                payload.put("subject", subject);
                payload.put("message", message);
                payload.put("sourceClient", "DESKTOP");
                String selRating = ratingBox.getValue();
                if (selRating != null && !selRating.startsWith("No")) {
                    payload.put("rating", Integer.parseInt(selRating.substring(0, 1)));
                }
                sendBtn.setDisable(true);
                UiComponents.runAsync(() -> api.submitFeedback(payload), created -> {
                    sendBtn.setDisable(false);
                    UiComponents.showInfo("Feedback Sent",
                            "Thank you! Reference: " + UiComponents.firstText(created, "referenceNumber")
                                    + " has been delivered privately to the Super Admin.");
                    loadUserFeedbackInto(host);
                }, err -> {
                    sendBtn.setDisable(false);
                    feedbackMsg.getStyleClass().setAll("error-label");
                    feedbackMsg.setText(err.getMessage());
                });
            });

            HBox topRow = new HBox(12,
                    growField("Feedback Type *", categoryBox),
                    growField("Rating (Optional)", ratingBox)
            );

            VBox formCard = UiComponents.glassCard("✍️ Send Private Feedback", new VBox(10,
                    topRow,
                    UiComponents.formField("Subject *", subjectField),
                    UiComponents.formField("Message *", messageArea),
                    feedbackMsg,
                    sendBtn
            ));

            TableView<JsonNode> historyTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Ref #", n -> UiComponents.firstText(n, "referenceNumber"), 120),
                    new UiComponents.ColumnSpec("Type", n -> UiComponents.firstText(n, "category"), 120),
                    new UiComponents.ColumnSpec("Rating", FeedbackPaneFactory::formatRating, 85),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subject"), 185),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 95),
                    new UiComponents.ColumnSpec("Super Admin Reply", n -> UiComponents.firstText(n, "superAdminReply"), 220),
                    new UiComponents.ColumnSpec("Sent", n -> UiComponents.shortTimestamp(UiComponents.firstText(n, "createdAt")), 135)
            ), items, "You have not submitted any feedback yet.");

            page.getChildren().addAll(
                    formCard,
                    UiComponents.glassCard("📬 My Submitted Feedback & Replies (" + items.size() + ")", historyTable)
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(UiComponents.glassCard("Unable to Load Feedback", new Label(ex.getMessage()))));
    }

    public Node buildSuperAdminFeedbackInbox() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading platform feedback inbox..."));
        loadSuperAdminFeedbackInto(host);
        return host;
    }

    private void loadSuperAdminFeedbackInto(StackPane host) {
        record InboxBundle(List<JsonNode> items, JsonNode summary) {}

        UiComponents.runAsync(() -> new InboxBundle(
                UiComponents.extractList(api.listAllFeedback()),
                api.getFeedbackSummary()
        ), bundle -> {
            List<JsonNode> items = bundle.items();
            JsonNode summary = bundle.summary();

            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "User Feedback Inbox",
                    "Review private feedback, star ratings, bug reports, and feature requests sent directly to you across all schools & roles."
            ));

            String avgText = summary.path("ratedCount").asLong(0) > 0
                    ? summary.path("averageRating").asText("0.0") + "/5"
                    : "—";
            long doneCount = summary.path("plannedCount").asLong(0) + summary.path("resolvedCount").asLong(0);

            HBox kpis = new HBox(12,
                    UiComponents.glossyKpiCard("💬", String.valueOf(summary.path("total").asLong(items.size())), "Total Feedback", null, "kpi-blue", null),
                    UiComponents.glossyKpiCard("🆕", String.valueOf(summary.path("newCount").asLong(0)), "New (Unread)", null, "kpi-red", null),
                    UiComponents.glossyKpiCard("⭐", avgText, "Average Rating", null, "kpi-blue", null),
                    UiComponents.glossyKpiCard("✅", String.valueOf(doneCount), "Planned / Resolved", null, "kpi-red", null)
            );
            page.getChildren().add(kpis);

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Ref #", n -> UiComponents.firstText(n, "referenceNumber"), 115),
                    new UiComponents.ColumnSpec("Sender", n -> UiComponents.firstText(n, "senderName") + " (" + UiComponents.firstText(n, "senderRole") + ")", 175),
                    new UiComponents.ColumnSpec("School", n -> UiComponents.firstText(n, "institutionName"), 145),
                    new UiComponents.ColumnSpec("Type", n -> UiComponents.firstText(n, "category"), 115),
                    new UiComponents.ColumnSpec("Rating", FeedbackPaneFactory::formatRating, 75),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subject"), 170),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 90),
                    new UiComponents.ColumnSpec("Source", n -> UiComponents.firstText(n, "sourceClient"), 75),
                    new UiComponents.ColumnSpec("Date", n -> UiComponents.shortTimestamp(UiComponents.firstText(n, "createdAt")), 130)
            ), items, "No user feedback received yet.");

            Label selectedMsg = new Label("Select a feedback row above to read the full message and reply.");
            selectedMsg.setWrapText(true);
            selectedMsg.getStyleClass().add("muted-label");

            ComboBox<String> statusBox = new ComboBox<>(FXCollections.observableArrayList(STATUSES));
            statusBox.setValue("REVIEWED");

            TextArea replyArea = new TextArea();
            replyArea.setPrefRowCount(3);
            replyArea.setPromptText("Write a reply to the user (this sends them an in-app notification)...");

            Button saveBtn = new Button("💾 Save Response & Notify User");
            saveBtn.getStyleClass().add("btn-primary");

            table.getSelectionModel().selectedItemProperty().addListener((obs, oldSel, sel) -> {
                if (sel == null) {
                    selectedMsg.setText("Select a feedback row above to read the full message and reply.");
                    return;
                }
                selectedMsg.getStyleClass().setAll("label");
                selectedMsg.setText(
                        "From: " + UiComponents.firstText(sel, "senderName")
                                + " [" + UiComponents.firstText(sel, "senderRole") + "]"
                                + " • Email: " + UiComponents.firstText(sel, "senderEmail")
                                + " • School: " + UiComponents.firstText(sel, "institutionName")
                                + "\n\n" + UiComponents.firstText(sel, "message")
                );
                String st = UiComponents.firstText(sel, "status");
                if (STATUSES.contains(st)) {
                    statusBox.setValue(st);
                }
                String existingReply = UiComponents.firstText(sel, "superAdminReply");
                replyArea.setText("-".equals(existingReply) ? "" : existingReply);
            });

            saveBtn.setOnAction(e -> {
                JsonNode sel = table.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select Feedback", "Please click a feedback row first.");
                    return;
                }
                String feedbackId = UiComponents.firstText(sel, "id");
                saveBtn.setDisable(true);
                UiComponents.runAsync(
                        () -> api.respondToFeedback(feedbackId, statusBox.getValue(), replyArea.getText()),
                        updated -> {
                            saveBtn.setDisable(false);
                            UiComponents.showInfo("Response Saved",
                                    UiComponents.firstText(updated, "referenceNumber") + " updated to "
                                            + statusBox.getValue() + " and sender notified.");
                            loadSuperAdminFeedbackInto(host);
                        },
                        err -> {
                            saveBtn.setDisable(false);
                            UiComponents.showError("Save Failed", err.getMessage());
                        }
                );
            });

            HBox statusRow = new HBox(10, new Label("Status:"), statusBox, saveBtn);
            statusRow.setAlignment(Pos.CENTER_LEFT);

            VBox replyCard = UiComponents.glassCard("💬 Review & Reply", new VBox(10, selectedMsg, replyArea, statusRow));

            page.getChildren().addAll(
                    UiComponents.glassCard("📥 All User Feedback (" + items.size() + ")", table),
                    replyCard
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(UiComponents.glassCard("Unable to Load Feedback Inbox", new Label(ex.getMessage()))));
    }

    private VBox growField(String label, Node field) {
        VBox box = UiComponents.formField(label, field);
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    private static String formatRating(JsonNode n) {
        JsonNode r = n.path("rating");
        if (r.isMissingNode() || r.isNull() || r.asInt(0) <= 0) {
            return "—";
        }
        int val = r.asInt();
        return "★".repeat(Math.min(5, val)) + " (" + val + ")";
    }
}
