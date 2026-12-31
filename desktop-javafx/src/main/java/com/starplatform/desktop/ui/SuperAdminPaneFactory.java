package com.starplatform.desktop.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.starplatform.desktop.api.StarApiClient;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.AreaChart;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Super Admin Desktop views (ONLY accessible when authenticated user has SUPER_ADMIN role).
 * Follows the glossy Royal Blue / Star Red / Frosted Glass mockup design with 100% live PostgreSQL data.
 */
public class SuperAdminPaneFactory {

    private final StarApiClient api;
    private final Consumer<String> navigate;

    public SuperAdminPaneFactory(StarApiClient api, Consumer<String> navigate) {
        this.api = api;
        this.navigate = navigate;
    }

    public Node buildDashboard() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading live platform dashboard from PostgreSQL..."));

        record Bundle(JsonNode dash, List<JsonNode> institutions, List<JsonNode> audits) {}

        UiComponents.runAsync(() -> new Bundle(
                api.getSuperAdminDashboard(),
                UiComponents.extractList(api.listInstitutions(null, 50)),
                UiComponents.extractList(api.listAuditLogs(10))
        ), bundle -> {
            JsonNode d = bundle.dash();
            long totalSchools = d.path("totalInstitutions").asLong(0);
            long activeSchools = d.path("activeInstitutions").asLong(0);
            long totalUsers = d.path("totalUsers").asLong(0);
            long activeSubs = d.path("activeSubscriptions").asLong(0);
            long auditToday = d.path("todayAuditActivities").asLong(0);
            long criticalEvents = d.path("criticalAuditEvents").asLong(0);

            VBox page = new VBox(16);

            // 1. Welcome Banner
            Button addSchoolQuick = new Button("+ Register New School");
            addSchoolQuick.getStyleClass().add("btn-primary");
            addSchoolQuick.setOnAction(e -> navigate.accept("sa-add-school"));

            HBox welcome = UiComponents.welcomeBanner(
                    "🎓",
                    "Welcome Back, Super Admin!",
                    "Manage all schools, monitor platform performance, and grow the STAR PLATFORM ecosystem.",
                    addSchoolQuick
            );

            // 2. 4 Alternating Glossy Blue / Red / Blue / Red KPI Cards (matching mockup!)
            HBox kpiRow = new HBox(14,
                    UiComponents.glossyKpiCard("🏫", String.valueOf(totalSchools), "Total Schools",
                            "Manage Schools →", "kpi-blue", () -> navigate.accept("sa-schools")),
                    UiComponents.glossyKpiCard("👥", String.valueOf(totalUsers), "Total Platform Users",
                            "View Schools →", "kpi-red", () -> navigate.accept("sa-schools")),
                    UiComponents.glossyKpiCard("💎", String.valueOf(activeSubs), "Active Subscriptions",
                            "View Packages →", "kpi-blue", () -> navigate.accept("sa-subscriptions")),
                    UiComponents.glossyKpiCard("🛡️", String.valueOf(auditToday), "Audit Events Today",
                            "Audit Logs →", "kpi-red", () -> navigate.accept("sa-audit"))
            );

            // 3. Middle 3-Column Bento Row: Schools Overview BarChart | Quick Actions 3x2 | Recent Activities
            BarChart<String, Number> barChart = buildSchoolsOverviewChart(bundle.institutions(), totalSchools, activeSchools, totalUsers, activeSubs);
            VBox overviewCard = UiComponents.glassCard("📊 Schools Overview", barChart);
            HBox.setHgrow(overviewCard, Priority.ALWAYS);
            overviewCard.setPrefWidth(420);

            GridPane quickGrid = new GridPane();
            quickGrid.setHgap(10);
            quickGrid.setVgap(10);
            quickGrid.add(UiComponents.quickActionTile("🏫", "Add School", () -> navigate.accept("sa-add-school")), 0, 0);
            quickGrid.add(UiComponents.quickActionTile("📋", "Schools", () -> navigate.accept("sa-schools")), 1, 0);
            quickGrid.add(UiComponents.quickActionTile("💎", "Plans", () -> navigate.accept("sa-subscriptions")), 2, 0);
            quickGrid.add(UiComponents.quickActionTile("🛡️", "Audit Logs", () -> navigate.accept("sa-audit")), 0, 1);
            quickGrid.add(UiComponents.quickActionTile("🎧", "Support", () -> navigate.accept("sa-support")), 1, 1);
            quickGrid.add(UiComponents.quickActionTile("🔄", "Refresh", () -> navigate.accept("sa-dashboard")), 2, 1);
            for (int c = 0; c < 3; c++) {
                javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
                cc.setPercentWidth(33.33);
                quickGrid.getColumnConstraints().add(cc);
            }
            VBox quickCard = UiComponents.glassCard("⚡ Quick Actions", quickGrid);
            quickCard.setPrefWidth(295);
            quickCard.setMinWidth(270);

            VBox activityList = new VBox(8);
            List<JsonNode> recent = bundle.audits().isEmpty()
                    ? UiComponents.extractList(d.path("recentActivities"))
                    : bundle.audits();
            if (recent.isEmpty()) {
                Label empty = new Label("No platform activities recorded yet.");
                empty.getStyleClass().add("muted-label");
                activityList.getChildren().add(empty);
            } else {
                int max = Math.min(recent.size(), 5);
                for (int i = 0; i < max; i++) {
                    JsonNode item = recent.get(i);
                    String action = UiComponents.firstText(item, "action");
                    String entity = UiComponents.firstText(item, "entityType");
                    String ts = UiComponents.shortTimestamp(UiComponents.firstText(item, "createdAt"));

                    Label title = new Label(action.replace('_', ' '));
                    title.getStyleClass().add("activity-title");
                    Label meta = new Label(entity + "  •  " + ts);
                    meta.getStyleClass().add("activity-meta");

                    VBox row = new VBox(2, title, meta);
                    row.getStyleClass().add("activity-row");
                    activityList.getChildren().add(row);
                }
            }
            Button viewAllAudit = new Button("View All →");
            viewAllAudit.getStyleClass().add("link-btn");
            viewAllAudit.setOnAction(e -> navigate.accept("sa-audit"));
            VBox recentCard = UiComponents.glassCard("🕒 Recent Activities", activityList, viewAllAudit);
            recentCard.setPrefWidth(300);
            recentCard.setMinWidth(265);

            HBox middleRow = new HBox(14, overviewCard, quickCard, recentCard);

            // 4. Bottom 3-Column Bento Row: School Distribution PieChart | System Statistics | Glossy CTA Promo Card
            PieChart pieChart = buildSchoolDistributionPie(bundle.institutions());
            VBox distCard = UiComponents.glassCard("🌐 School Distribution", pieChart);
            distCard.setPrefWidth(330);
            HBox.setHgrow(distCard, Priority.ALWAYS);

            HBox miniStats = new HBox(8,
                    UiComponents.miniStat("🏫", String.valueOf(activeSchools), "Active"),
                    UiComponents.miniStat("👥", String.valueOf(totalUsers), "Users"),
                    UiComponents.miniStat("💎", String.valueOf(activeSubs), "Plans"),
                    UiComponents.miniStat("⚠️", String.valueOf(criticalEvents), "Critical")
            );
            AreaChart<String, Number> trendChart = buildSystemTrendChart(totalSchools, activeSchools, totalUsers, activeSubs, auditToday);
            VBox statsBody = new VBox(10, miniStats, trendChart);
            VBox statsCard = UiComponents.glassCard("📈 System Statistics", statsBody);
            statsCard.setPrefWidth(340);
            HBox.setHgrow(statsCard, Priority.ALWAYS);

            VBox promoCard = buildPromoBannerCard();
            promoCard.setPrefWidth(300);
            promoCard.setMinWidth(265);

            HBox bottomRow = new HBox(14, distCard, statsCard, promoCard);

            page.getChildren().addAll(welcome, kpiRow, middleRow, bottomRow);
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load Super Admin dashboard", ex)));

        return host;
    }

    public Node buildSchoolsDirectory() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading registered schools..."));
        loadSchoolsInto(host, "");
        return host;
    }

    private void loadSchoolsInto(StackPane host, String searchTerm) {
        UiComponents.runAsync(() -> UiComponents.extractList(api.listInstitutions(searchTerm, 50)), schools -> {
            VBox page = new VBox(14);

            Button addBtn = new Button("+ Register New School");
            addBtn.getStyleClass().add("btn-gold");
            addBtn.setOnAction(e -> navigate.accept("sa-add-school"));

            HBox hero = UiComponents.heroBanner(
                    "Registered Institutions (" + schools.size() + ")",
                    "Search, inspect, suspend, or activate educational institutions on STAR PLATFORM.",
                    addBtn
            );

            TextField searchField = new TextField(searchTerm);
            searchField.setPromptText("Search by school name, code, or district...");
            searchField.setPrefWidth(300);
            Button searchBtn = new Button("Search");
            searchBtn.getStyleClass().add("btn-primary");
            searchBtn.setOnAction(e -> loadSchoolsInto(host, searchField.getText()));
            searchField.setOnAction(e -> loadSchoolsInto(host, searchField.getText()));

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Code", n -> UiComponents.firstText(n, "institutionCode", "code"), 85),
                    new UiComponents.ColumnSpec("Institution Name", n -> UiComponents.firstText(n, "institutionName", "name"), 190),
                    new UiComponents.ColumnSpec("Type", n -> UiComponents.firstText(n, "institutionType", "type"), 110),
                    new UiComponents.ColumnSpec("District", n -> UiComponents.firstText(n, "district"), 110),
                    new UiComponents.ColumnSpec("Email", n -> UiComponents.firstText(n, "email"), 170),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 95)
            ), schools, "No schools found. Click '+ Register New School' to add your first institution.");

            Button suspendBtn = new Button("Suspend Selected");
            suspendBtn.getStyleClass().add("btn-danger");
            suspendBtn.setOnAction(e -> {
                JsonNode sel = table.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a School", "Please click a school row in the table first.");
                    return;
                }
                TextInputDialog dlg = new TextInputDialog("Administrative review");
                dlg.setTitle("Suspend Institution");
                dlg.setHeaderText("Suspend " + UiComponents.firstText(sel, "institutionName", "name"));
                dlg.setContentText("Reason for suspension:");
                dlg.showAndWait().ifPresent(reason -> {
                    String id = UiComponents.firstText(sel, "id");
                    UiComponents.runAsync(
                            () -> api.suspendInstitution(id, reason.isBlank() ? "Suspended by Super Admin" : reason),
                            ok -> {
                                UiComponents.showInfo("School Suspended", "Institution status updated to SUSPENDED.");
                                loadSchoolsInto(host, searchField.getText());
                            },
                            err -> UiComponents.showError("Suspend Failed", err.getMessage())
                    );
                });
            });

            Button activateBtn = new Button("Activate Selected");
            activateBtn.getStyleClass().add("btn-success");
            activateBtn.setOnAction(e -> {
                JsonNode sel = table.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a School", "Please click a school row in the table first.");
                    return;
                }
                String id = UiComponents.firstText(sel, "id");
                UiComponents.runAsync(
                        () -> api.activateInstitution(id),
                        ok -> {
                            UiComponents.showInfo("School Activated", "Institution status updated to ACTIVE.");
                            loadSchoolsInto(host, searchField.getText());
                        },
                        err -> UiComponents.showError("Activate Failed", err.getMessage())
                );
            });

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox toolbar = new HBox(10, searchField, searchBtn, spacer, activateBtn, suspendBtn);
            toolbar.setAlignment(Pos.CENTER_LEFT);

            VBox cardBody = new VBox(12, toolbar, table);
            page.getChildren().addAll(hero, UiComponents.glassCard("🏫 Institutions Directory", cardBody));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load institutions", ex)));
    }

    public Node buildAddSchoolForm() {
        VBox page = new VBox(14);

        Button backBtn = new Button("← Back to Schools");
        backBtn.getStyleClass().add("btn-ghost");
        backBtn.setOnAction(e -> navigate.accept("sa-schools"));

        HBox hero = UiComponents.heroBanner(
                "Register New Institution",
                "Create a new school tenant, provision its School Admin account, and assign its subscription package.",
                backBtn
        );

        TextField codeField = new TextField();
        codeField.setPromptText("e.g. TTJS or GVSS");
        TextField nameField = new TextField();
        nameField.setPromptText("Official school name");
        ComboBox<String> typeBox = new ComboBox<>(FXCollections.observableArrayList(
                "PRIMARY", "SECONDARY", "VOCATIONAL", "TECHNICAL", "COLLEGE", "UNIVERSITY"));
        typeBox.setValue("SECONDARY");
        typeBox.setMaxWidth(Double.MAX_VALUE);

        TextField districtField = new TextField();
        districtField.setPromptText("e.g. Kampala");
        TextField emailField = new TextField();
        emailField.setPromptText("info@school.ac.ug");
        TextField phoneField = new TextField();
        phoneField.setPromptText("+256 700 123 456");
        TextField mottoField = new TextField();
        mottoField.setPromptText("Together for Academic Excellence");
        TextField adminEmailField = new TextField();
        adminEmailField.setPromptText("admin@school.ac.ug");
        PasswordField adminPassField = new PasswordField();
        adminPassField.setPromptText("Minimum 8 characters");

        ComboBox<String> planBox = new ComboBox<>(FXCollections.observableArrayList(
                "STANDARD_UG", "PREMIUM_UG", "FREE_TIER"));
        planBox.setValue("STANDARD_UG");
        planBox.setMaxWidth(Double.MAX_VALUE);

        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(12);
        for (int c = 0; c < 2; c++) {
            javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
            cc.setPercentWidth(50);
            grid.getColumnConstraints().add(cc);
        }

        grid.add(UiComponents.formField("School Code *", codeField), 0, 0);
        grid.add(UiComponents.formField("School Name *", nameField), 1, 0);
        grid.add(UiComponents.formField("Institution Type *", typeBox), 0, 1);
        grid.add(UiComponents.formField("District", districtField), 1, 1);
        grid.add(UiComponents.formField("Official Email *", emailField), 0, 2);
        grid.add(UiComponents.formField("Phone Number", phoneField), 1, 2);
        grid.add(UiComponents.formField("School Motto", mottoField), 0, 3, 2, 1);
        grid.add(UiComponents.formField("School Admin Email (Optional)", adminEmailField), 0, 4);
        grid.add(UiComponents.formField("School Admin Password", adminPassField), 1, 4);
        grid.add(UiComponents.formField("Subscription Package *", planBox), 0, 5, 2, 1);

        Label feedback = new Label();
        Button saveBtn = new Button("💾 Save School to PostgreSQL");
        saveBtn.getStyleClass().add("btn-primary");
        Button resetBtn = new Button("Reset");
        resetBtn.getStyleClass().add("btn-outline");

        // Live Preview Sheet on right
        Label prevName = new Label("School Name");
        prevName.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #0d47a1;");
        Label prevType = new Label("SECONDARY");
        prevType.getStyleClass().add("muted-label");
        Label prevMotto = new Label("\"Together for Academic Excellence\"");
        prevMotto.setStyle("-fx-font-style: italic; -fx-text-fill: #d50000;");
        Label prevLoc = new Label("📍 Kampala, UG");
        Label prevEmail = new Label("✉️ info@school.ac.ug");
        Label prevPlan = new Label("💎 Package: STANDARD_UG");
        prevPlan.setStyle("-fx-font-weight: bold; -fx-text-fill: #1b873f;");

        Runnable syncPreview = () -> {
            prevName.setText(nameField.getText().isBlank() ? "School Name" : nameField.getText());
            prevType.setText(typeBox.getValue());
            prevMotto.setText("\"" + (mottoField.getText().isBlank() ? "Together for Academic Excellence" : mottoField.getText()) + "\"");
            prevLoc.setText("📍 " + (districtField.getText().isBlank() ? "Kampala" : districtField.getText()) + ", UG");
            prevEmail.setText("✉️ " + (emailField.getText().isBlank() ? "info@school.ac.ug" : emailField.getText()));
            prevPlan.setText("💎 Package: " + planBox.getValue());
        };
        nameField.textProperty().addListener((o, a, b) -> syncPreview.run());
        mottoField.textProperty().addListener((o, a, b) -> syncPreview.run());
        districtField.textProperty().addListener((o, a, b) -> syncPreview.run());
        emailField.textProperty().addListener((o, a, b) -> syncPreview.run());
        typeBox.valueProperty().addListener((o, a, b) -> syncPreview.run());
        planBox.valueProperty().addListener((o, a, b) -> syncPreview.run());

        VBox previewSheet = new VBox(8,
                UiComponents.framedOfficialLogo(84),
                prevName, prevType, prevMotto, prevLoc, prevEmail, prevPlan
        );
        previewSheet.setAlignment(Pos.CENTER);
        previewSheet.getStyleClass().add("preview-sheet");

        resetBtn.setOnAction(e -> {
            codeField.clear();
            nameField.clear();
            districtField.clear();
            emailField.clear();
            phoneField.clear();
            mottoField.clear();
            adminEmailField.clear();
            adminPassField.clear();
            feedback.setText("");
            syncPreview.run();
        });

        saveBtn.setOnAction(e -> {
            if (codeField.getText().isBlank() || nameField.getText().isBlank() || emailField.getText().isBlank()) {
                feedback.getStyleClass().setAll("error-label");
                feedback.setText("School Code, Name, and Official Email are required.");
                return;
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("institutionCode", codeField.getText().trim());
            payload.put("institutionName", nameField.getText().trim());
            payload.put("institutionType", typeBox.getValue());
            payload.put("district", districtField.getText().trim());
            payload.put("email", emailField.getText().trim());
            payload.put("phoneNumber", phoneField.getText().trim());
            payload.put("motto", mottoField.getText().trim());
            if (!adminEmailField.getText().isBlank()) {
                payload.put("adminEmail", adminEmailField.getText().trim());
                payload.put("adminPassword", adminPassField.getText());
            }
            payload.put("subscriptionPlanCode", planBox.getValue());

            saveBtn.setDisable(true);
            feedback.getStyleClass().setAll("muted-label");
            feedback.setText("Registering school in PostgreSQL...");

            UiComponents.runAsync(() -> api.createInstitution(payload), created -> {
                saveBtn.setDisable(false);
                UiComponents.showInfo("School Registered!",
                        UiComponents.firstText(created, "institutionName", "name") + " (" +
                        UiComponents.firstText(created, "institutionCode", "code") + ") is now active on STAR PLATFORM.");
                navigate.accept("sa-schools");
            }, err -> {
                saveBtn.setDisable(false);
                feedback.getStyleClass().setAll("error-label");
                feedback.setText("Error: " + err.getMessage());
            });
        });

        HBox actions = new HBox(10, saveBtn, resetBtn);
        VBox formCard = UiComponents.glassCard("➕ School Information", new VBox(12, grid, feedback, actions));
        HBox.setHgrow(formCard, Priority.ALWAYS);

        VBox previewCard = UiComponents.glassCard("👁️ Live School Preview", previewSheet);
        previewCard.setPrefWidth(290);
        previewCard.setMinWidth(260);

        page.getChildren().addAll(hero, new HBox(14, formCard, previewCard));
        return page;
    }

    public Node buildSubscriptionsView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading subscription packages..."));
        UiComponents.runAsync(() -> UiComponents.extractList(api.listSubscriptionPlans()), plans -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Subscriptions & Plans",
                    "Manage platform packages and expired-plan Free Access transitions (zero data loss on expiry)."
            ));

            HBox cards = new HBox(14);
            String[] colors = {"kpi-green", "kpi-blue", "kpi-red"};
            for (int i = 0; i < plans.size(); i++) {
                JsonNode p = plans.get(i);
                String name = UiComponents.firstText(p, "planName");
                String code = UiComponents.firstText(p, "planCode");
                String price = UiComponents.formatMoney(p.path("priceAmount"), UiComponents.firstText(p, "currencyCode"));
                String interval = UiComponents.firstText(p, "billingInterval");
                String desc = UiComponents.firstText(p, "description");

                Label priceLbl = new Label(price + " / " + interval);
                priceLbl.setStyle("-fx-font-size: 20px; -fx-font-weight: 900; -fx-text-fill: #0d47a1;");
                Label codeLbl = new Label("Code: " + code);
                codeLbl.getStyleClass().add("field-label");
                Label descLbl = new Label(desc);
                descLbl.setWrapText(true);
                descLbl.getStyleClass().add("muted-label");

                VBox badgeTop = new VBox(4, new Label(name));
                badgeTop.setPadding(new Insets(10, 14, 10, 14));
                badgeTop.getStyleClass().addAll("kpi-card", colors[i % colors.length]);
                ((Label) badgeTop.getChildren().get(0)).getStyleClass().add("kpi-label");

                VBox planCard = new VBox(10, badgeTop, priceLbl, codeLbl, descLbl);
                planCard.setPadding(new Insets(16));
                planCard.getStyleClass().add("glass-card");
                HBox.setHgrow(planCard, Priority.ALWAYS);
                planCard.setMaxWidth(Double.MAX_VALUE);
                cards.getChildren().add(planCard);
            }

            page.getChildren().add(cards);
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load subscription plans", ex)));
        return host;
    }

    public Node buildAuditLogsView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading platform audit trail..."));
        UiComponents.runAsync(() -> UiComponents.extractList(api.listAuditLogs(50)), logs -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Platform Audit Trail",
                    "Append-only log of school registrations, subscription updates, security events, and administrative actions."
            ));

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Timestamp", n -> UiComponents.shortTimestamp(UiComponents.firstText(n, "createdAt")), 150),
                    new UiComponents.ColumnSpec("Action", n -> UiComponents.firstText(n, "action"), 165),
                    new UiComponents.ColumnSpec("Entity", n -> UiComponents.firstText(n, "entityType"), 120),
                    new UiComponents.ColumnSpec("Level", n -> UiComponents.firstText(n, "level"), 85),
                    new UiComponents.ColumnSpec("Reason / Details", n -> UiComponents.firstText(n, "reason"), 220)
            ), logs, "No audit events recorded yet.");

            page.getChildren().add(UiComponents.glassCard("🛡️ Recent Audit Logs (" + logs.size() + ")", table));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load audit logs", ex)));
        return host;
    }

    public Node buildSupportTicketsView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading support tickets..."));
        loadSupportTicketsInto(host);
        return host;
    }

    private void loadSupportTicketsInto(StackPane host) {
        UiComponents.runAsync(() -> UiComponents.extractList(api.listSupportTickets()), tickets -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Help & Support Desk",
                    "Track, review, and resolve support tickets submitted by registered schools."
            ));

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Reference", n -> UiComponents.firstText(n, "referenceNumber"), 115),
                    new UiComponents.ColumnSpec("Requester", n -> UiComponents.firstText(n, "requesterName"), 140),
                    new UiComponents.ColumnSpec("School", n -> UiComponents.firstText(n, "institutionName"), 145),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subject"), 175),
                    new UiComponents.ColumnSpec("Category", n -> UiComponents.firstText(n, "category"), 100),
                    new UiComponents.ColumnSpec("Priority", n -> UiComponents.firstText(n, "priority"), 80),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 95),
                    new UiComponents.ColumnSpec("Resolution Notes", n -> UiComponents.firstText(n, "resolutionNotes"), 165),
                    new UiComponents.ColumnSpec("Created", n -> UiComponents.shortTimestamp(UiComponents.firstText(n, "createdAt")), 130)
            ), tickets, "No support tickets submitted yet.");

            Label selectedMeta = new Label("Select a ticket row to inspect requester details and description.");
            selectedMeta.setWrapText(true);
            selectedMeta.getStyleClass().add("muted-label");

            ComboBox<String> statusBox = new ComboBox<>(FXCollections.observableArrayList(
                    "OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"));
            statusBox.setValue("RESOLVED");
            TextField notesField = new TextField();
            notesField.setPromptText("Resolution notes for the school...");
            HBox.setHgrow(notesField, Priority.ALWAYS);

            table.getSelectionModel().selectedItemProperty().addListener((obs, oldSel, sel) -> {
                if (sel == null) {
                    selectedMeta.getStyleClass().setAll("muted-label");
                    selectedMeta.setText("Select a ticket row to inspect requester details and description.");
                    return;
                }
                selectedMeta.getStyleClass().setAll("label");
                selectedMeta.setText(
                        "From: " + UiComponents.firstText(sel, "requesterName")
                                + " • Email: " + UiComponents.firstText(sel, "requesterEmail")
                                + " • School: " + UiComponents.firstText(sel, "institutionName")
                                + "\n" + UiComponents.firstText(sel, "description")
                );
            });

            Button updateBtn = new Button("✅ Update Selected Ticket");
            updateBtn.getStyleClass().add("btn-primary");
            updateBtn.setOnAction(e -> {
                JsonNode sel = table.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a Ticket", "Please click a support ticket row first.");
                    return;
                }
                String ticketId = UiComponents.firstText(sel, "id");
                updateBtn.setDisable(true);
                UiComponents.runAsync(
                        () -> api.updateSupportTicketStatus(ticketId, statusBox.getValue(), notesField.getText()),
                        updated -> {
                            updateBtn.setDisable(false);
                            UiComponents.showInfo("Ticket Updated",
                                    UiComponents.firstText(updated, "referenceNumber") + " is now " + statusBox.getValue()
                                            + " and the requester has been notified.");
                            loadSupportTicketsInto(host);
                        },
                        err -> {
                            updateBtn.setDisable(false);
                            UiComponents.showError("Update Failed", err.getMessage());
                        }
                );
            });

            HBox actionBar = new HBox(10, statusBox, notesField, updateBtn);
            actionBar.setAlignment(Pos.CENTER_LEFT);

            page.getChildren().add(UiComponents.glassCard("🎧 Support Tickets (" + tickets.size() + ")", new VBox(10, actionBar, selectedMeta, table)));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load support tickets", ex)));
    }

    public Node buildPlatformPaymentsView() {
        StackPane host = new StackPane();
        loadPlatformPaymentsInto(host);
        return host;
    }

    private void loadPlatformPaymentsInto(StackPane host) {
        host.getChildren().setAll(UiComponents.loadingBox("Loading STAR PLATFORM subscription revenue & school collections..."));
        record RevenueBundle(JsonNode subRevenue, JsonNode schoolSummary) {}
        UiComponents.runAsync(() -> new RevenueBundle(
                api.getSuperAdminSubscriptionRevenue(),
                api.getSuperAdminPaymentSummary()
        ), bundle -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Platform Revenue & School Collections",
                    "Track STAR PLATFORM's own subscription revenue separately from school fee collections."
            ));

            // TAB 1: My Subscription Revenue (Schools -> STAR PLATFORM)
            JsonNode rev = bundle.subRevenue();
            String revCurr = UiComponents.firstText(rev, "currencyCode");
            if ("-".equals(revCurr)) revCurr = "UGX";
            List<JsonNode> subPayments = UiComponents.extractList(rev.path("payments"));

            HBox subKpis = new HBox(14,
                    UiComponents.glossyKpiCard("👑", UiComponents.formatMoney(rev.path("totalRevenueUgx"), revCurr), "STAR PLATFORM Subscription Revenue", null, "kpi-green", null),
                    UiComponents.glossyKpiCard("🧾", String.valueOf(rev.path("totalPaymentsCount").asLong(0)), "Subscription Payments", null, "kpi-blue", null),
                    UiComponents.glossyKpiCard("🏫", String.valueOf(rev.path("payingSchoolsCount").asLong(0)), "Paying Schools", null, "kpi-purple", null)
            );
            final String rCurr = revCurr;
            TableView<JsonNode> subTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Receipt No.", n -> UiComponents.firstText(n, "receiptNumber"), 150),
                    new UiComponents.ColumnSpec("School", n -> UiComponents.firstText(n, "institutionName"), 170),
                    new UiComponents.ColumnSpec("Plan", n -> UiComponents.firstText(n, "planName", "planCode"), 120),
                    new UiComponents.ColumnSpec("Amount", n -> UiComponents.formatMoney(n.path("amountUgx"), rCurr), 120),
                    new UiComponents.ColumnSpec("Method", n -> UiComponents.firstText(n, "paymentMethod"), 110),
                    new UiComponents.ColumnSpec("Paid On", n -> UiComponents.shortTimestamp(UiComponents.firstText(n, "paidAt")), 140)
            ), subPayments, "No school subscription payments recorded yet.");

            Button dlSubBtn = new Button("📄 Download Selected Subscription Receipt PDF");
            dlSubBtn.getStyleClass().add("btn-primary");
            dlSubBtn.setOnAction(ev -> {
                JsonNode sel = subTable.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a Receipt", "Click a subscription payment row first.");
                    return;
                }
                String payId = UiComponents.firstText(sel, "id");
                dlSubBtn.setDisable(true);
                UiComponents.runAsync(() -> api.downloadSuperAdminSubscriptionReceiptPdf(payId), doc -> {
                    dlSubBtn.setDisable(false);
                    UiComponents.savePdfWithChooser(host.getScene() != null ? host.getScene().getWindow() : null,
                            doc.bytes(), doc.filename());
                }, err -> {
                    dlSubBtn.setDisable(false);
                    UiComponents.showError("Download Failed", err.getMessage());
                });
            });
            VBox tab1Body = new VBox(14, subKpis, UiComponents.glassCard("👑 Schools → STAR PLATFORM Ledger (" + subPayments.size() + ")", new VBox(10, dlSubBtn, subTable)));
            tab1Body.setPadding(new Insets(12, 0, 0, 0));

            // TAB 2: School Fee Collections Oversight (Parents & Students -> Schools)
            JsonNode sum = bundle.schoolSummary();
            String feeCurr = UiComponents.firstText(sum, "currencyCode");
            if ("-".equals(feeCurr)) feeCurr = "UGX";
            List<JsonNode> schools = UiComponents.extractList(sum.path("schools"));

            HBox feeKpis = new HBox(14,
                    UiComponents.glossyKpiCard("💰", UiComponents.formatMoney(sum.path("totalCollected"), feeCurr), "School Fees Collected", null, "kpi-green", null),
                    UiComponents.glossyKpiCard("🧾", UiComponents.formatMoney(sum.path("totalPending"), feeCurr), "Outstanding Balances", null, "kpi-red", null),
                    UiComponents.glossyKpiCard("💳", String.valueOf(sum.path("totalPaymentsCount").asLong(0)), "School Fee Payments", null, "kpi-blue", null)
            );
            final String fCurr = feeCurr;
            TableView<JsonNode> rollupTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("School", n -> UiComponents.firstText(n, "institutionName"), 180),
                    new UiComponents.ColumnSpec("Code", n -> UiComponents.firstText(n, "institutionCode"), 90),
                    new UiComponents.ColumnSpec("Total Billed", n -> UiComponents.formatMoney(n.path("totalBilled"), fCurr), 120),
                    new UiComponents.ColumnSpec("Collected", n -> UiComponents.formatMoney(n.path("totalCollected"), fCurr), 120),
                    new UiComponents.ColumnSpec("Pending", n -> UiComponents.formatMoney(n.path("totalPending"), fCurr), 120),
                    new UiComponents.ColumnSpec("Payments", n -> UiComponents.firstText(n, "paymentCount"), 80)
            ), schools, "No school fee collections recorded yet.");

            VBox scopedHost = new VBox(10, new Label("Select a school row above and click 'Inspect Selected School' to view school-scoped payments."));
            Button inspectBtn = new Button("🏫 Inspect Selected School Payments");
            inspectBtn.getStyleClass().add("btn-primary");
            inspectBtn.setOnAction(ev -> {
                JsonNode sel = rollupTable.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a School", "Please explicitly select a school row first.");
                    return;
                }
                String schoolId = UiComponents.firstText(sel, "institutionId");
                String schoolLabel = UiComponents.firstText(sel, "institutionName");
                scopedHost.getChildren().setAll(UiComponents.loadingBox("Loading payments for " + schoolLabel + "..."));
                UiComponents.runAsync(() -> api.listSuperAdminSchoolPayments(schoolId), scoped -> {
                    List<JsonNode> payRows = UiComponents.extractList(scoped.path("payments"));
                    TableView<JsonNode> payTable = UiComponents.buildTable(List.of(
                            new UiComponents.ColumnSpec("Receipt No.", n -> UiComponents.firstText(n, "receiptNumber"), 140),
                            new UiComponents.ColumnSpec("Student", n -> UiComponents.firstText(n, "studentName"), 150),
                            new UiComponents.ColumnSpec("Invoice", n -> UiComponents.firstText(n, "invoiceNumber"), 120),
                            new UiComponents.ColumnSpec("Amount", n -> UiComponents.formatMoney(n.path("amountPaid"), fCurr), 120),
                            new UiComponents.ColumnSpec("Method", n -> UiComponents.firstText(n, "paymentMethod"), 110),
                            new UiComponents.ColumnSpec("Date", n -> UiComponents.firstText(n, "paymentDate"), 100)
                    ), payRows, "No fee payments recorded for " + schoolLabel + " yet.");

                    Button dlFeeBtn = new Button("📄 Download School Fee Receipt PDF");
                    dlFeeBtn.getStyleClass().add("btn-outline");
                    dlFeeBtn.setOnAction(e2 -> {
                        JsonNode pSel = payTable.getSelectionModel().getSelectedItem();
                        if (pSel == null) {
                            UiComponents.showInfo("Select a Payment", "Click a payment row first.");
                            return;
                        }
                        String pId = UiComponents.firstText(pSel, "paymentId", "id");
                        dlFeeBtn.setDisable(true);
                        UiComponents.runAsync(() -> api.downloadSuperAdminSchoolReceiptPdf(schoolId, pId), doc -> {
                            dlFeeBtn.setDisable(false);
                            UiComponents.savePdfWithChooser(host.getScene() != null ? host.getScene().getWindow() : null,
                                    doc.bytes(), doc.filename());
                        }, err -> {
                            dlFeeBtn.setDisable(false);
                            UiComponents.showError("Receipt Download Failed", err.getMessage());
                        });
                    });
                    scopedHost.getChildren().setAll(new VBox(10, dlFeeBtn, payTable));
                }, err -> scopedHost.getChildren().setAll(errorCard("Unable to load school payments", err)));
            });

            VBox tab2Body = new VBox(14,
                    feeKpis,
                    UiComponents.glassCard("📊 Aggregated Fee Collections by School", new VBox(10, inspectBtn, rollupTable)),
                    UiComponents.glassCard("🏫 Selected School Payments (Explicit Selection Required)", scopedHost)
            );
            tab2Body.setPadding(new Insets(12, 0, 0, 0));

            javafx.scene.control.TabPane tabs = new javafx.scene.control.TabPane();
            tabs.setTabClosingPolicy(javafx.scene.control.TabPane.TabClosingPolicy.UNAVAILABLE);
            tabs.getTabs().addAll(
                    new javafx.scene.control.Tab("👑 My Subscription Revenue (Schools → STAR PLATFORM)", tab1Body),
                    new javafx.scene.control.Tab("🏫 School Fee Collections Oversight (Parents & Students → Schools)", tab2Body)
            );
            page.getChildren().add(tabs);
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load platform payment data", ex)));
    }

    private BarChart<String, Number> buildSchoolsOverviewChart(
            List<JsonNode> institutions,
            long totalSchools,
            long activeSchools,
            long totalUsers,
            long activeSubs
    ) {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setLegendVisible(true);
        chart.setPrefHeight(215);
        chart.setMinHeight(195);

        XYChart.Series<String, Number> primarySeries = new XYChart.Series<>();
        primarySeries.setName("Active / Count");
        XYChart.Series<String, Number> secondarySeries = new XYChart.Series<>();
        secondarySeries.setName("Platform Metric");

        if (!institutions.isEmpty()) {
            Map<String, Integer> byType = new LinkedHashMap<>();
            for (JsonNode inst : institutions) {
                String type = UiComponents.firstText(inst, "institutionType", "type");
                byType.merge(type, 1, Integer::sum);
            }
            byType.forEach((type, count) -> primarySeries.getData().add(new XYChart.Data<>(type, count)));
            secondarySeries.getData().add(new XYChart.Data<>("Users", totalUsers));
            secondarySeries.getData().add(new XYChart.Data<>("Plans", activeSubs));
        } else {
            primarySeries.getData().add(new XYChart.Data<>("Schools", totalSchools));
            primarySeries.getData().add(new XYChart.Data<>("Active", activeSchools));
            secondarySeries.getData().add(new XYChart.Data<>("Users", totalUsers));
            secondarySeries.getData().add(new XYChart.Data<>("Plans", activeSubs));
        }

        chart.getData().addAll(primarySeries, secondarySeries);
        return chart;
    }

    private PieChart buildSchoolDistributionPie(List<JsonNode> institutions) {
        Map<String, Integer> byType = new LinkedHashMap<>();
        for (JsonNode inst : institutions) {
            String type = UiComponents.firstText(inst, "institutionType", "type");
            byType.merge(type, 1, Integer::sum);
        }
        PieChart pie = new PieChart();
        pie.setAnimated(false);
        pie.setLabelsVisible(true);
        pie.setLegendVisible(true);
        pie.setPrefHeight(190);
        if (byType.isEmpty()) {
            pie.getData().add(new PieChart.Data("No Schools Yet", 1));
        } else {
            byType.forEach((type, count) -> pie.getData().add(new PieChart.Data(type + " (" + count + ")", count)));
        }
        return pie;
    }

    private AreaChart<String, Number> buildSystemTrendChart(
            long schools, long active, long users, long subs, long audits
    ) {
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        AreaChart<String, Number> chart = new AreaChart<>(x, y);
        chart.setAnimated(false);
        chart.setLegendVisible(false);
        chart.setPrefHeight(115);
        chart.setMinHeight(105);

        XYChart.Series<String, Number> s = new XYChart.Series<>();
        s.getData().add(new XYChart.Data<>("Schools", schools));
        s.getData().add(new XYChart.Data<>("Active", active));
        s.getData().add(new XYChart.Data<>("Plans", subs));
        s.getData().add(new XYChart.Data<>("Users", users));
        s.getData().add(new XYChart.Data<>("Audits", audits));
        chart.getData().add(s);
        return chart;
    }

    private VBox buildPromoBannerCard() {
        ImageView logo = UiComponents.loadOfficialLogo(78);
        Label title = new Label("STAR PLATFORM");
        title.getStyleClass().add("promo-title");
        Label sub = new Label("Empowering Education Across Multiple Schools");
        sub.getStyleClass().add("promo-sub");
        sub.setWrapText(true);

        Button cta = new Button("Manage Schools →");
        cta.getStyleClass().add("btn-gold");
        cta.setOnAction(e -> navigate.accept("sa-schools"));

        VBox box = new VBox(10);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(18));
        box.getStyleClass().add("promo-card");
        if (logo != null) {
            StackPane logoPill = new StackPane(logo);
            logoPill.getStyleClass().add("logo-frame");
            logoPill.setMaxWidth(Region.USE_PREF_SIZE);
            box.getChildren().add(logoPill);
        }
        box.getChildren().addAll(title, sub, cta);
        return box;
    }

    private Node errorCard(String title, Throwable ex) {
        Label msg = new Label(ex.getMessage() != null ? ex.getMessage() : "Unexpected error communicating with backend.");
        msg.getStyleClass().add("error-label");
        msg.setWrapText(true);
        Button retry = new Button("Retry");
        retry.getStyleClass().add("btn-primary");
        retry.setOnAction(e -> navigate.accept("sa-dashboard"));
        return UiComponents.glassCard("⚠️ " + title, new VBox(10, msg, retry));
    }
}
