package com.starplatform.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.starplatform.desktop.api.StarApiClient;
import com.starplatform.desktop.ui.FeedbackPaneFactory;
import com.starplatform.desktop.ui.SchoolAdminPaneFactory;
import com.starplatform.desktop.ui.StudentPortalPaneFactory;
import com.starplatform.desktop.ui.SuperAdminPaneFactory;
import com.starplatform.desktop.ui.TeacherPortalPaneFactory;
import com.starplatform.desktop.ui.UiComponents;
import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * STAR PLATFORM JavaFX 21 Desktop Application.
 * Glossy Royal Blue / Star Red / Frosted Glass UI consuming /api/v1 over HTTP
 * with strict role & multi-tenant isolation and the exact original STAR
 * PLATFORM logo.
 */
public class StarDesktopApp extends Application {

    private final StarApiClient apiClient = new StarApiClient(
            System.getProperty("star.api.url", "http://localhost:8080/api/v1"));

    private Stage primaryStage;
    private final Map<String, Button> navButtons = new LinkedHashMap<>();
    private ScrollPane contentScroll;
    private String activeRoute;
    private String primaryRole;
    private SuperAdminPaneFactory superAdminViews;
    private SchoolAdminPaneFactory schoolAdminViews;
    private TeacherPortalPaneFactory teacherViews;
    private StudentPortalPaneFactory studentViews;

    private record NavItem(String route, String label) {
    }

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        stage.setTitle("STAR PLATFORM — Learn • Manage • Excel");
        stage.setMinWidth(1020);
        stage.setMinHeight(680);
        showLoginScene();
        stage.show();
    }

    private void showLoginScene() {
        VBox root = new VBox(18);
        root.setAlignment(Pos.CENTER);
        root.getStyleClass().add("login-root");
        root.setPadding(new Insets(32));

        StackPane logoFrame = UiComponents.framedOfficialLogo(150);
        logoFrame.setMaxWidth(Region.USE_PREF_SIZE);

        VBox card = new VBox(12);
        card.setMaxWidth(420);
        card.getStyleClass().add("login-card");
        card.setPadding(new Insets(28));

        Label heading = new Label("Welcome Back");
        heading.getStyleClass().add("login-title");
        Label subtitle = new Label("Sign in to STAR PLATFORM Desktop (" + apiClient.getBaseUrl() + ")");
        subtitle.getStyleClass().add("login-subtitle");
        subtitle.setWrapText(true);

        Label healthPill = new Label("Checking API connection...");
        healthPill.getStyleClass().add("pill-live");
        UiComponents.runAsync(apiClient::getHealth, health -> {
            healthPill.setText("● Live API Connected (v" + health.path("version").asText("1.0.0") + ")");
            healthPill.getStyleClass().setAll("pill-live");
        }, err -> {
            healthPill.setText("● Backend Offline — Start Spring Boot on port 8080");
            healthPill.getStyleClass().setAll("pill-offline");
        });

        TextField identifierField = new TextField();
        identifierField.setPromptText("Email, Staff ID (KSA-TEA-001), or Admission No.");
        PasswordField passwordField = new PasswordField();
        passwordField.setPromptText("Enter your password");

        Label statusLabel = new Label();
        statusLabel.getStyleClass().add("error-label");
        statusLabel.setWrapText(true);

        Button loginBtn = new Button("Login to STAR PLATFORM →");
        loginBtn.getStyleClass().add("btn-primary");
        loginBtn.setMaxWidth(Double.MAX_VALUE);

        Runnable doLogin = () -> {
            String id = identifierField.getText().trim();
            String pwd = passwordField.getText();
            if (id.isEmpty() || pwd.isEmpty()) {
                statusLabel.setText("Please enter your Registration Number / Email and Password.");
                return;
            }
            loginBtn.setDisable(true);
            statusLabel.getStyleClass().setAll("muted-label");
            statusLabel.setText("Authenticating securely via /api/v1/auth/login...");

            UiComponents.runAsync(() -> apiClient.login(id, pwd),
                    this::showWorkspaceScene,
                    ex -> {
                        statusLabel.getStyleClass().setAll("error-label");
                        statusLabel.setText("Login failed: " + ex.getMessage());
                        loginBtn.setDisable(false);
                    });
        };

        loginBtn.setOnAction(e -> doLogin.run());
        passwordField.setOnAction(e -> doLogin.run());

        card.getChildren().addAll(
                heading,
                subtitle,
                healthPill,
                UiComponents.formField("Email / Registration Number", identifierField),
                UiComponents.formField("Password", passwordField),
                statusLabel,
                loginBtn);

        root.getChildren().addAll(logoFrame, card);

        Scene scene = new Scene(root, 1180, 740);
        attachStylesheet(scene);
        primaryStage.setScene(scene);
    }

    private void showWorkspaceScene(JsonNode authData) {
        JsonNode user = authData.path("user");
        this.primaryRole = StarApiClient.resolvePrimaryRole(user);
        String firstName = user.path("firstName").asText("User");
        String lastName = user.path("lastName").asText("");
        String fullName = (firstName + " " + lastName).trim();
        String schoolName = UiComponents.firstText(user.path("institution"), "name", "institutionName");
        if ("-".equals(schoolName)) {
            schoolName = "Registered School";
        }

        this.superAdminViews = "SUPER_ADMIN".equals(primaryRole)
                ? new SuperAdminPaneFactory(apiClient, this::navigate)
                : null;
        this.teacherViews = "TEACHER".equals(primaryRole)
                ? new TeacherPortalPaneFactory(apiClient, schoolName, this::navigate)
                : null;
        this.studentViews = "STUDENT".equals(primaryRole)
                ? new StudentPortalPaneFactory(apiClient, schoolName, this::navigate)
                : null;
        this.schoolAdminViews = ("SCHOOL_ADMIN".equals(primaryRole) || "ACCOUNTANT".equals(primaryRole))
                ? new SchoolAdminPaneFactory(apiClient, schoolName, this::navigate)
                : null;

        BorderPane appRoot = new BorderPane();
        appRoot.getStyleClass().add("app-root");
        appRoot.setPadding(new Insets(12));

        // 1. Floating Rounded Glossy Royal Blue Left Sidebar (matching mockup!)
        VBox sidebar = buildSidebar(primaryRole, schoolName);
        BorderPane.setMargin(sidebar, new Insets(0, 14, 0, 0));
        appRoot.setLeft(sidebar);

        // 2. Right Column: Dual Frosted Top Glass Pills + Scrollable Module Workspace
        HBox topHeader = buildDualTopHeader(primaryRole, schoolName, fullName);

        contentScroll = new ScrollPane();
        contentScroll.setFitToWidth(true);
        contentScroll.getStyleClass().add("content-scroll");
        contentScroll.setPadding(new Insets(12, 4, 12, 0));

        VBox rightColumn = new VBox(10, topHeader, contentScroll);
        VBox.setVgrow(contentScroll, Priority.ALWAYS);
        appRoot.setCenter(rightColumn);

        Scene scene = new Scene(appRoot, 1320, 820);
        attachStylesheet(scene);
        primaryStage.setScene(scene);

        String defaultRoute = switch (primaryRole) {
            case "SUPER_ADMIN" -> "sa-dashboard";
            case "TEACHER" -> "tea-overview";
            case "STUDENT" -> "stu-overview";
            case "PARENT" -> "par-overview";
            default -> "sch-dashboard";
        };
        navigate(defaultRoute);
    }

    private VBox buildSidebar(String role, String schoolName) {
        navButtons.clear();

        VBox sidebar = new VBox(7);
        sidebar.setPrefWidth(228);
        sidebar.setMinWidth(215);
        sidebar.setPadding(new Insets(16, 12, 14, 12));
        sidebar.getStyleClass().add("sidebar");

        StackPane logoFrame = UiComponents.framedOfficialLogo(122);
        logoFrame.setMaxWidth(Region.USE_PREF_SIZE);
        VBox logoBox = new VBox(logoFrame);
        logoBox.setAlignment(Pos.CENTER);
        logoBox.setPadding(new Insets(0, 0, 8, 0));
        sidebar.getChildren().add(logoBox);

        String sectionHeader = switch (role) {
            case "SUPER_ADMIN" -> "SUPER ADMIN MENU";
            case "TEACHER" -> "TEACHER PORTAL";
            case "STUDENT" -> "STUDENT PORTAL";
            case "PARENT" -> "PARENT PORTAL";
            default -> schoolName.toUpperCase(Locale.ROOT);
        };
        Label sectionLbl = new Label(sectionHeader);
        sectionLbl.getStyleClass().add("sidebar-section");
        sectionLbl.setWrapText(true);
        sidebar.getChildren().add(sectionLbl);

        List<NavItem> items = switch (role) {
            case "SUPER_ADMIN" -> List.of(
                    new NavItem("sa-dashboard", "🏠   Dashboard"),
                    new NavItem("sa-schools", "🏫   Schools"),
                    new NavItem("sa-add-school", "➕   Add School"),
                    new NavItem("sa-subscriptions", "💎   Subscriptions"),
                    new NavItem("sa-payments", "💳   Platform Payments"),
                    new NavItem("sa-audit", "🛡️   Audit Logs"),
                    new NavItem("sa-support", "🎧   Help & Support"),
                    new NavItem("sa-feedback", "💬   User Feedback"));
            case "TEACHER" -> List.of(
                    new NavItem("tea-overview", "🏠   My Workspace"),
                    new NavItem("tea-attendance", "📋   Attendance"),
                    new NavItem("tea-marks", "📝   Marks & Grades"),
                    new NavItem("usr-feedback", "💬   Send Feedback"));
            case "STUDENT" -> List.of(
                    new NavItem("stu-overview", "🏠   My Overview"),
                    new NavItem("stu-results", "📊   Results & Report Card"),
                    new NavItem("stu-attendance", "📋   Attendance"),
                    new NavItem("stu-finance", "💰   Fees & Receipts"),
                    new NavItem("stu-library", "📖   Library"),
                    new NavItem("usr-feedback", "💬   Send Feedback"));
            case "PARENT" -> List.of(
                    new NavItem("par-overview", "🏠   My Children & Fees"),
                    new NavItem("usr-feedback", "💬   Send Feedback"));
            default -> List.of(
                    new NavItem("sch-dashboard", "🏠   Dashboard"),
                    new NavItem("sch-students", "🎓   Students"),
                    new NavItem("sch-teachers", "👨‍🏫   Teachers"),
                    new NavItem("sch-classes", "🏛️   Classes"),
                    new NavItem("sch-subjects", "📚   Subjects"),
                    new NavItem("sch-finance", "💰   Finance (UGX)"),
                    new NavItem("sch-billing", "👑   Subscription & Billing"),
                    new NavItem("sch-library", "📖   Library"),
                    new NavItem("sch-support", "📢   Notices & Support"),
                    new NavItem("usr-feedback", "💬   Send Feedback"));
        };

        for (NavItem item : items) {
            Button btn = new Button(item.label());
            btn.getStyleClass().add("nav-btn");
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setOnAction(e -> navigate(item.route()));
            navButtons.put(item.route(), btn);
            sidebar.getChildren().add(btn);
        }

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        Button logoutBtn = new Button("🚪   Logout");
        logoutBtn.getStyleClass().add("btn-danger");
        logoutBtn.setMaxWidth(Double.MAX_VALUE);
        logoutBtn.setOnAction(e -> {
            UiComponents.runAsync(() -> {
                apiClient.logout();
                return true;
            }, ok -> showLoginScene(), err -> showLoginScene());
        });

        Region stripeWhite = new Region();
        stripeWhite.getStyleClass().add("sidebar-stripe-white");
        Region stripeRed = new Region();
        stripeRed.getStyleClass().add("sidebar-stripe-red");
        VBox bottomAccent = new VBox(3, stripeWhite, stripeRed);
        bottomAccent.setPadding(new Insets(8, 2, 0, 2));

        sidebar.getChildren().addAll(spacer, logoutBtn, bottomAccent);
        return sidebar;
    }

    private HBox buildDualTopHeader(String role, String schoolName, String fullName) {
        boolean isSuperAdmin = "SUPER_ADMIN".equals(role);
        // Left Glass Pill: STAR PLATFORM (Super Admin) or Isolated School Name
        Region accentBar = new Region();
        accentBar.getStyleClass().add("brand-accent-bar");
        accentBar.setPrefHeight(36);

        VBox brandTexts = new VBox(1);
        if (isSuperAdmin) {
            Label starLbl = new Label("STAR ");
            starLbl.getStyleClass().add("brand-star");
            Label platLbl = new Label("PLATFORM");
            platLbl.getStyleClass().add("brand-platform");
            HBox titleLine = new HBox(starLbl, platLbl);
            Label sub = new Label("Multi-School Management System");
            sub.getStyleClass().add("topbar-sub");
            brandTexts.getChildren().addAll(titleLine, sub);
        } else {
            Label schTitle = new Label(schoolName);
            schTitle.getStyleClass().add("brand-star");
            String subText = switch (role) {
                case "TEACHER" -> "Teacher Self-Service Workspace • Isolated Tenant";
                case "STUDENT" -> "Student Academic Portal • Isolated Tenant";
                case "PARENT" -> "Parent & Guardian Portal • Isolated Tenant";
                default -> "School Management Workspace • Isolated Tenant";
            };
            Label sub = new Label(subText);
            sub.getStyleClass().add("topbar-sub");
            brandTexts.getChildren().addAll(schTitle, sub);
        }

        HBox leftPill = new HBox(10, accentBar, brandTexts);
        leftPill.setAlignment(Pos.CENTER_LEFT);
        leftPill.setPadding(new Insets(10, 18, 10, 14));
        leftPill.getStyleClass().add("top-glass-pill");

        // Right Glass Pill: Role Pill + Live Indicator + Refresh + User Pill + Live
        // Date Pill
        String roleTitle = switch (role) {
            case "SUPER_ADMIN" -> "👑  Super Admin";
            case "TEACHER" -> "👨‍🏫  Teacher Portal";
            case "STUDENT" -> "🎓  Student Portal";
            case "PARENT" -> "👨‍👩‍👧  Parent Portal";
            case "ACCOUNTANT" -> "💼  Accountant";
            default -> "🏫  School Admin";
        };
        Label roleLbl = new Label(roleTitle);
        roleLbl.getStyleClass().add("role-pill-title");
        HBox rolePill = new HBox(roleLbl);
        rolePill.setAlignment(Pos.CENTER);
        rolePill.getStyleClass().add("role-pill-dark");

        Label livePill = new Label("● Live PG 18");
        livePill.getStyleClass().add("pill-live");

        Button refreshBtn = new Button("🔄");
        refreshBtn.getStyleClass().add("btn-outline");
        refreshBtn.setOnAction(e -> {
            if (activeRoute != null)
                navigate(activeRoute);
        });

        Label userNameLbl = new Label("👤 " + fullName);
        userNameLbl.getStyleClass().add("user-pill-name");
        HBox userPill = new HBox(userNameLbl);
        userPill.setAlignment(Pos.CENTER);
        userPill.getStyleClass().add("user-pill");

        String todayStr = LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH));
        Label datePill = new Label("📅  " + todayStr);
        datePill.getStyleClass().add("date-pill");

        Button changePwdBtn = new Button("🔒 Password");
        changePwdBtn.getStyleClass().add("btn-outline");
        changePwdBtn.setOnAction(e -> showChangePasswordDialog());

        HBox rightPill = new HBox(10, rolePill, livePill, refreshBtn, userPill, datePill, changePwdBtn);
        rightPill.setAlignment(Pos.CENTER_RIGHT);
        rightPill.setPadding(new Insets(8, 14, 8, 14));
        rightPill.getStyleClass().add("top-glass-pill");
        HBox.setHgrow(rightPill, Priority.ALWAYS);

        HBox bar = new HBox(12, leftPill, rightPill);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private void navigate(String route) {
        this.activeRoute = route;
        navButtons.forEach((key, btn) -> {
            btn.getStyleClass().removeAll("nav-btn", "nav-btn-active");
            btn.getStyleClass().add(key.equals(route) ? "nav-btn-active" : "nav-btn");
        });

        Node view;
        if ("sa-feedback".equals(route) && superAdminViews != null) {
            view = new FeedbackPaneFactory(apiClient).buildSuperAdminFeedbackInbox();
        } else if ("usr-feedback".equals(route)) {
            view = new FeedbackPaneFactory(apiClient).buildUserFeedbackView();
        } else if (superAdminViews != null) {
            view = switch (route) {
                case "sa-schools" -> superAdminViews.buildSchoolsDirectory();
                case "sa-add-school" -> superAdminViews.buildAddSchoolForm();
                case "sa-subscriptions" -> superAdminViews.buildSubscriptionsView();
                case "sa-payments" -> superAdminViews.buildPlatformPaymentsView();
                case "sa-audit" -> superAdminViews.buildAuditLogsView();
                case "sa-support" -> superAdminViews.buildSupportTicketsView();
                default -> superAdminViews.buildDashboard();
            };
        } else if (teacherViews != null) {
            view = switch (route) {
                case "tea-attendance" -> teacherViews.buildAttendanceView();
                case "tea-marks" -> teacherViews.buildMarksView();
                default -> teacherViews.buildOverview();
            };
        } else if (studentViews != null) {
            view = switch (route) {
                case "stu-results" -> studentViews.buildResultsView();
                case "stu-attendance" -> studentViews.buildAttendanceView();
                case "stu-finance" -> studentViews.buildFinanceView();
                case "stu-library" -> studentViews.buildLibraryView();
                default -> studentViews.buildOverview();
            };
        } else if ("PARENT".equals(primaryRole)) {
            view = buildParentOverviewPane();
        } else {
            view = switch (route) {
                case "sch-students" -> schoolAdminViews.buildStudentsView();
                case "sch-teachers" -> schoolAdminViews.buildTeachersView();
                case "sch-classes" -> schoolAdminViews.buildClassesView();
                case "sch-subjects" -> schoolAdminViews.buildSubjectsView();
                case "sch-finance" -> schoolAdminViews.buildFinanceView();
                case "sch-billing" -> schoolAdminViews.buildBillingView();
                case "sch-library" -> schoolAdminViews.buildLibraryView();
                case "sch-support" -> schoolAdminViews.buildSupportView();
                default -> schoolAdminViews.buildDashboard();
            };
        }

        VBox wrapper = new VBox(view);
        wrapper.setPadding(new Insets(2, 8, 18, 2));
        contentScroll.setContent(wrapper);
        contentScroll.setVvalue(0);
    }

    private Node buildParentOverviewPane() {
        VBox container = new VBox(14);
        container.getChildren().add(UiComponents.loadingBox("Loading Parent Portal from /api/v1/portal/parent/me..."));
        UiComponents.runAsync(apiClient::getParentPortalOverview, data -> {
            container.getChildren().clear();
            String schoolName = UiComponents.firstText(data.path("school"), "name", "institutionName");
            List<JsonNode> children = UiComponents.extractList(data.path("children"));
            String rawCurrency = UiComponents.firstText(data, "currencyCode");
            final String currency = "-".equals(rawCurrency) ? "UGX" : rawCurrency;

            container.getChildren().add(UiComponents.welcomeBanner(
                    "👨‍👩‍👧",
                    "Parent Portal — " + schoolName,
                    "View your linked children, academic results, UGX fee invoices, and download official PDF report cards."
            ));

            HBox kpis = new HBox(12,
                    UiComponents.glossyKpiCard("🎓", String.valueOf(children.size()), "Linked Children", null, "kpi-blue", null),
                    UiComponents.glossyKpiCard("💰", UiComponents.formatMoney(data.path("totalBalance"), currency), "Outstanding Fees", null, "kpi-red", null),
                    UiComponents.glossyKpiCard("✅", UiComponents.formatMoney(data.path("totalPaid"), currency), "Total Paid", null, "kpi-blue", null)
            );
            container.getChildren().add(kpis);

            var childrenTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Admission No", n -> UiComponents.firstText(n.path("student"), "admissionNumber"), 130),
                    new UiComponents.ColumnSpec("Student Name", n -> {
                        JsonNode st = n.path("student");
                        return (UiComponents.firstText(st, "firstName") + " " + UiComponents.firstText(st, "lastName")).trim();
                    }, 180),
                    new UiComponents.ColumnSpec("Class", n -> UiComponents.firstText(n, "activeClassName", "className"), 130),
                    new UiComponents.ColumnSpec("Relationship", n -> UiComponents.firstText(n, "relationship"), 110),
                    new UiComponents.ColumnSpec("Balance", n -> UiComponents.formatMoney(n.path("totalBalance"), currency), 120),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n.path("student"), "status"), 100)
            ), children, "No linked children found for this parent account yet.");

            Button dlReportBtn = new Button("📄 Download Selected Child Report Card PDF");
            dlReportBtn.getStyleClass().add("btn-primary");
            dlReportBtn.setOnAction(e -> {
                JsonNode selected = childrenTable.getSelectionModel().getSelectedItem();
                if (selected == null && !children.isEmpty()) selected = children.get(0);
                if (selected == null) {
                    UiComponents.showInfo("No Child Selected", "No linked child is available for report card download.");
                    return;
                }
                String studentId = UiComponents.firstText(selected.path("student"), "id");
                if ("-".equals(studentId)) {
                    studentId = UiComponents.firstText(selected, "studentId", "id");
                }
                final String targetId = studentId;
                dlReportBtn.setDisable(true);
                UiComponents.runAsync(() -> apiClient.downloadParentReportCardPdf(targetId), doc -> {
                    dlReportBtn.setDisable(false);
                    UiComponents.savePdfWithChooser(primaryStage, doc.bytes(), doc.filename());
                }, err -> {
                    dlReportBtn.setDisable(false);
                    UiComponents.showError("Report Card Unavailable", err.getMessage());
                });
            });

            container.getChildren().add(UiComponents.glassCard("Linked Children", childrenTable, dlReportBtn));

            List<JsonNode> invoices = new java.util.ArrayList<>();
            for (JsonNode child : children) {
                invoices.addAll(UiComponents.extractList(child.path("invoices")));
            }
            final String cur = currency;
            var invTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Invoice #", n -> UiComponents.firstText(n, "invoiceNumber"), 130),
                    new UiComponents.ColumnSpec("Fee Category", n -> UiComponents.firstText(n, "feeCategory"), 150),
                    new UiComponents.ColumnSpec("Total", n -> UiComponents.formatMoney(n.path("totalAmount"), cur), 120),
                    new UiComponents.ColumnSpec("Paid", n -> UiComponents.formatMoney(n.path("amountPaid"), cur), 120),
                    new UiComponents.ColumnSpec("Balance", n -> UiComponents.formatMoney(n.path("balance"), cur), 120),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 100)
            ), invoices, "No fee invoices recorded yet.");
            container.getChildren().add(UiComponents.glassCard("UGX Fee Invoices", invTable));
        }, err -> {
            container.getChildren().clear();
            Label errorLbl = new Label("Failed to load Parent Portal: " + err.getMessage());
            errorLbl.getStyleClass().add("error-label");
            container.getChildren().add(UiComponents.glassCard("Parent Portal", errorLbl));
        });
        return container;
    }

    private void showChangePasswordDialog() {
        Stage dialog = new Stage();
        dialog.initOwner(primaryStage);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Change Password — STAR PLATFORM");
        UiComponents.applyAppIcon(dialog);
        dialog.setResizable(false);

        PasswordField curField = new PasswordField();
        curField.setPromptText("Enter current password");
        PasswordField newField = new PasswordField();
        newField.setPromptText("Minimum 8 characters");
        PasswordField confField = new PasswordField();
        confField.setPromptText("Re-enter new password");

        Label feedback = new Label();
        feedback.setWrapText(true);

        Button submitBtn = new Button("🔑 Update Password");
        submitBtn.getStyleClass().add("btn-primary");
        Button cancelBtn = new Button("Cancel");
        cancelBtn.getStyleClass().add("btn-outline");
        cancelBtn.setOnAction(e -> dialog.close());

        submitBtn.setOnAction(e -> {
            String cur = curField.getText();
            String nw = newField.getText();
            String conf = confField.getText();
            if (cur == null || cur.isEmpty()) {
                feedback.getStyleClass().setAll("error-label");
                feedback.setText("Please enter your current password.");
                return;
            }
            if (nw == null || nw.length() < 8) {
                feedback.getStyleClass().setAll("error-label");
                feedback.setText("New password must be at least 8 characters long.");
                return;
            }
            if (!nw.equals(conf)) {
                feedback.getStyleClass().setAll("error-label");
                feedback.setText("New passwords do not match.");
                return;
            }
            if (nw.equals(cur)) {
                feedback.getStyleClass().setAll("error-label");
                feedback.setText("New password must be different from your current password.");
                return;
            }
            submitBtn.setDisable(true);
            feedback.getStyleClass().setAll("muted-label");
            feedback.setText("Updating password...");
            UiComponents.runAsync(() -> {
                apiClient.changeOwnPassword(cur, nw);
                return true;
            }, ok -> {
                dialog.close();
                UiComponents.showInfo("Password Updated",
                        "Your password has been updated successfully. Your new password is active immediately.");
            }, err -> {
                submitBtn.setDisable(false);
                feedback.getStyleClass().setAll("error-label");
                feedback.setText(err.getMessage());
            });
        });

        HBox actions = new HBox(10, cancelBtn, submitBtn);
        actions.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(12,
                UiComponents.formField("Current Password *", curField),
                UiComponents.formField("New Password *", newField),
                UiComponents.formField("Confirm New Password *", confField),
                feedback,
                actions
        );
        root.setPadding(new Insets(20));
        root.setPrefWidth(390);
        root.getStyleClass().add("login-card");

        Scene scene = new Scene(root);
        attachStylesheet(scene);
        dialog.setScene(scene);
        dialog.showAndWait();
    }

    private void attachStylesheet(Scene scene) {
        var css = getClass().getResource("/styles/star-desktop.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
