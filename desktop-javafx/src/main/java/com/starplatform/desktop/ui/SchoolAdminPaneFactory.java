package com.starplatform.desktop.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.starplatform.desktop.api.StarApiClient;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Strictly tenant-isolated School Admin Desktop views.
 * Displays ONLY the logged-in school's own data (enforced by JWT + PostgreSQL RLS).
 * NEVER renders Super Admin branding, controls, or cross-school data.
 */
public class SchoolAdminPaneFactory {

    private final StarApiClient api;
    private final String schoolName;
    private final Consumer<String> navigate;

    public SchoolAdminPaneFactory(StarApiClient api, String schoolName, Consumer<String> navigate) {
        this.api = api;
        this.schoolName = (schoolName == null || schoolName.isBlank()) ? "Registered School" : schoolName;
        this.navigate = navigate;
    }

    public Node buildDashboard() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading " + schoolName + " dashboard..."));

        record Bundle(JsonNode dash, JsonNode finance) {}

        UiComponents.runAsync(() -> {
            JsonNode dash = api.getSchoolDashboard();
            JsonNode fin;
            try {
                fin = api.getFinanceSummary();
            } catch (Exception ignored) {
                fin = null;
            }
            return new Bundle(dash, fin);
        }, bundle -> {
            JsonNode d = bundle.dash();
            long totalStudents = d.path("totalStudents").asLong(0);
            long totalTeachers = d.path("totalTeachers").asLong(0);
            long totalClasses = d.path("totalClasses").asLong(0);
            long totalSubjects = d.path("totalSubjects").asLong(0);
            List<JsonNode> recentStudents = UiComponents.extractList(d.path("recentStudents"));

            VBox page = new VBox(16);

            Button addStudentQuick = new Button("+ Register Student");
            addStudentQuick.getStyleClass().add("btn-primary");
            addStudentQuick.setOnAction(e -> navigate.accept("sch-students"));

            HBox welcome = UiComponents.welcomeBanner(
                    "🏫",
                    "Welcome to " + schoolName + "!",
                    "Manage students, teaching staff, classes, subjects, UGX fees, and library records in one workspace.",
                    addStudentQuick
            );

            // 4 Alternating Glossy Blue / Red / Blue / Red KPI Cards
            HBox kpiRow = new HBox(14,
                    UiComponents.glossyKpiCard("🎓", String.valueOf(totalStudents), "Total Students",
                            "Manage Students →", "kpi-blue", () -> navigate.accept("sch-students")),
                    UiComponents.glossyKpiCard("👨‍🏫", String.valueOf(totalTeachers), "Teaching Staff",
                            "Manage Teachers →", "kpi-red", () -> navigate.accept("sch-teachers")),
                    UiComponents.glossyKpiCard("🏛️", String.valueOf(totalClasses), "Classes & Units",
                            "View Classes →", "kpi-blue", () -> navigate.accept("sch-classes")),
                    UiComponents.glossyKpiCard("📚", String.valueOf(totalSubjects), "Active Subjects",
                            "Manage Subjects →", "kpi-red", () -> navigate.accept("sch-subjects"))
            );

            // Middle 3-Column Row: School Overview BarChart | Quick Actions 3x2 | Recent Students
            CategoryAxis xAxis = new CategoryAxis();
            NumberAxis yAxis = new NumberAxis();
            BarChart<String, Number> barChart = new BarChart<>(xAxis, yAxis);
            barChart.setAnimated(false);
            barChart.setLegendVisible(false);
            barChart.setPrefHeight(215);
            XYChart.Series<String, Number> series = new XYChart.Series<>();
            series.getData().add(new XYChart.Data<>("Students", totalStudents));
            series.getData().add(new XYChart.Data<>("Teachers", totalTeachers));
            series.getData().add(new XYChart.Data<>("Classes", totalClasses));
            series.getData().add(new XYChart.Data<>("Subjects", totalSubjects));
            barChart.getData().add(series);

            VBox overviewCard = UiComponents.glassCard("📊 School Overview", barChart);
            HBox.setHgrow(overviewCard, Priority.ALWAYS);
            overviewCard.setPrefWidth(400);

            GridPane quickGrid = new GridPane();
            quickGrid.setHgap(10);
            quickGrid.setVgap(10);
            quickGrid.add(UiComponents.quickActionTile("🎓", "Add Student", () -> navigate.accept("sch-students")), 0, 0);
            quickGrid.add(UiComponents.quickActionTile("👨‍🏫", "Add Teacher", () -> navigate.accept("sch-teachers")), 1, 0);
            quickGrid.add(UiComponents.quickActionTile("🏛️", "Add Class", () -> navigate.accept("sch-classes")), 2, 0);
            quickGrid.add(UiComponents.quickActionTile("📚", "Subjects", () -> navigate.accept("sch-subjects")), 0, 1);
            quickGrid.add(UiComponents.quickActionTile("💰", "Finance", () -> navigate.accept("sch-finance")), 1, 1);
            quickGrid.add(UiComponents.quickActionTile("📖", "Library", () -> navigate.accept("sch-library")), 2, 1);
            for (int c = 0; c < 3; c++) {
                javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
                cc.setPercentWidth(33.33);
                quickGrid.getColumnConstraints().add(cc);
            }
            VBox quickCard = UiComponents.glassCard("⚡ Quick Actions", quickGrid);
            quickCard.setPrefWidth(295);
            quickCard.setMinWidth(270);

            VBox recentList = new VBox(8);
            if (recentStudents.isEmpty()) {
                Label empty = new Label("No students registered yet. Add your first student!");
                empty.getStyleClass().add("muted-label");
                empty.setWrapText(true);
                recentList.getChildren().add(empty);
            } else {
                int max = Math.min(recentStudents.size(), 5);
                for (int i = 0; i < max; i++) {
                    JsonNode st = recentStudents.get(i);
                    String full = UiComponents.firstText(st, "firstName") + " " + UiComponents.firstText(st, "lastName");
                    String adm = UiComponents.firstText(st, "admissionNumber");
                    String status = UiComponents.firstText(st, "status");
                    Label title = new Label(full);
                    title.getStyleClass().add("activity-title");
                    Label meta = new Label(adm + "  •  " + status);
                    meta.getStyleClass().add("activity-meta");
                    VBox row = new VBox(2, title, meta);
                    row.getStyleClass().add("activity-row");
                    recentList.getChildren().add(row);
                }
            }
            Button viewAllStudents = new Button("View All →");
            viewAllStudents.getStyleClass().add("link-btn");
            viewAllStudents.setOnAction(e -> navigate.accept("sch-students"));
            VBox recentCard = UiComponents.glassCard("🎓 Recent Admissions", recentList, viewAllStudents);
            recentCard.setPrefWidth(295);
            recentCard.setMinWidth(260);

            // Bottom Row: Composition PieChart | Finance Snapshot
            PieChart pie = new PieChart();
            pie.setAnimated(false);
            pie.setPrefHeight(180);
            if (totalStudents + totalTeachers + totalClasses + totalSubjects == 0) {
                pie.getData().add(new PieChart.Data("Ready for Setup", 1));
            } else {
                if (totalStudents > 0) pie.getData().add(new PieChart.Data("Students (" + totalStudents + ")", totalStudents));
                if (totalTeachers > 0) pie.getData().add(new PieChart.Data("Teachers (" + totalTeachers + ")", totalTeachers));
                if (totalClasses > 0) pie.getData().add(new PieChart.Data("Classes (" + totalClasses + ")", totalClasses));
                if (totalSubjects > 0) pie.getData().add(new PieChart.Data("Subjects (" + totalSubjects + ")", totalSubjects));
            }
            VBox pieCard = UiComponents.glassCard("🌐 Academic Composition", pie);
            HBox.setHgrow(pieCard, Priority.ALWAYS);

            JsonNode fin = bundle.finance();
            String curr = fin != null ? UiComponents.firstText(fin, "currencyCode") : "UGX";
            HBox finStats = new HBox(10,
                    UiComponents.miniStat("💵", fin != null ? UiComponents.formatMoney(fin.path("totalIncome"), curr) : "UGX 0", "Collected"),
                    UiComponents.miniStat("🧾", fin != null ? UiComponents.formatMoney(fin.path("pendingFees"), curr) : "UGX 0", "Pending Fees"),
                    UiComponents.miniStat("📉", fin != null ? UiComponents.formatMoney(fin.path("totalExpenses"), curr) : "UGX 0", "Expenses")
            );
            Button openFinance = new Button("Open Finance →");
            openFinance.getStyleClass().add("btn-primary");
            openFinance.setOnAction(e -> navigate.accept("sch-finance"));
            VBox finCard = UiComponents.glassCard("💰 Finance Snapshot (" + curr + ")", new VBox(12, finStats, openFinance));
            HBox.setHgrow(finCard, Priority.ALWAYS);

            page.getChildren().addAll(
                    welcome,
                    kpiRow,
                    new HBox(14, overviewCard, quickCard, recentCard),
                    new HBox(14, pieCard, finCard)
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load school dashboard", ex)));

        return host;
    }

    public Node buildStudentsView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading students..."));
        loadStudentsInto(host, "");
        return host;
    }

    private void loadStudentsInto(StackPane host, String searchTerm) {
        UiComponents.runAsync(() -> api.listStudents(searchTerm, 50), pageData -> {
            List<JsonNode> students = UiComponents.extractList(pageData);
            long totalStudents = UiComponents.extractTotalCount(pageData);
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Student Management (" + totalStudents + ")",
                    "Register students, provision Student Portal logins, and download official PDF report cards."
            ));

            TextField searchField = new TextField(searchTerm);
            searchField.setPromptText("Search by name or admission number...");
            searchField.setPrefWidth(240);
            Button searchBtn = new Button("Search");
            searchBtn.getStyleClass().add("btn-primary");
            searchBtn.setOnAction(e -> loadStudentsInto(host, searchField.getText()));
            searchField.setOnAction(e -> loadStudentsInto(host, searchField.getText()));

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Admission No.", n -> UiComponents.firstText(n, "admissionNumber"), 125),
                    new UiComponents.ColumnSpec("Full Name", n -> UiComponents.firstText(n, "firstName") + " " + UiComponents.firstText(n, "lastName"), 155),
                    new UiComponents.ColumnSpec("Gender", n -> UiComponents.firstText(n, "gender"), 75),
                    new UiComponents.ColumnSpec("Guardian", n -> UiComponents.firstText(n, "guardianName"), 125),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 85),
                    new UiComponents.ColumnSpec("Portal Login", n -> n.path("portalAccountLinked").asBoolean(false) ? "✅ Linked" : "Not linked", 95)
            ), students, "No students registered yet.");

            Button portalBtn = new Button("🔑 Portal Login");
            portalBtn.getStyleClass().add("btn-outline");
            portalBtn.setOnAction(e -> {
                JsonNode sel = table.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a Student", "Click a student row in the table first to manage their portal login.");
                    return;
                }
                String fullName = (UiComponents.firstText(sel, "firstName") + " " + UiComponents.firstText(sel, "lastName")).trim();
                PortalAccountDialogHelper.open(
                        api,
                        "STUDENT",
                        UiComponents.firstText(sel, "id"),
                        fullName,
                        UiComponents.firstText(sel, "admissionNumber"),
                        UiComponents.firstText(sel, "email"),
                        () -> loadStudentsInto(host, searchField.getText())
                );
            });

            Button pdfBtn = new Button("📄 Report Card PDF");
            pdfBtn.getStyleClass().add("btn-outline");
            pdfBtn.setOnAction(e -> {
                JsonNode sel = table.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a Student", "Click a student row in the table first to download their PDF Report Card.");
                    return;
                }
                String stId = UiComponents.firstText(sel, "id");
                pdfBtn.setDisable(true);
                UiComponents.runAsync(() -> api.downloadStudentReportCardPdf(stId), doc -> {
                    pdfBtn.setDisable(false);
                    UiComponents.savePdfWithChooser(host.getScene() != null ? host.getScene().getWindow() : null,
                            doc.bytes(), doc.filename());
                }, err -> {
                    pdfBtn.setDisable(false);
                    UiComponents.showError("Report Card Failed", err.getMessage());
                });
            });

            javafx.scene.layout.Region spacer = new javafx.scene.layout.Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox toolbar = new HBox(8, searchField, searchBtn, spacer, portalBtn, pdfBtn);
            toolbar.setAlignment(Pos.CENTER_LEFT);

            VBox listCard = UiComponents.glassCard("🎓 Registered Students", new VBox(10, toolbar, table));
            HBox.setHgrow(listCard, Priority.ALWAYS);

            // Registration Form
            TextField firstField = new TextField();
            TextField lastField = new TextField();
            ComboBox<String> genderBox = new ComboBox<>(FXCollections.observableArrayList("Female", "Male"));
            genderBox.setValue("Female");
            genderBox.setMaxWidth(Double.MAX_VALUE);
            TextField guardianField = new TextField();
            TextField guardianPhoneField = new TextField();
            guardianPhoneField.setPromptText("+256 700 ...");
            Label feedback = new Label();

            Button saveBtn = new Button("✔ Save Student");
            saveBtn.getStyleClass().add("btn-success");
            saveBtn.setMaxWidth(Double.MAX_VALUE);
            saveBtn.setOnAction(e -> {
                if (firstField.getText().isBlank() || lastField.getText().isBlank()) {
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText("First Name and Last Name are required.");
                    return;
                }
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("firstName", firstField.getText().trim());
                payload.put("lastName", lastField.getText().trim());
                payload.put("gender", genderBox.getValue());
                if (!guardianField.getText().isBlank()) payload.put("guardianName", guardianField.getText().trim());
                if (!guardianPhoneField.getText().isBlank()) payload.put("guardianPhone", guardianPhoneField.getText().trim());

                saveBtn.setDisable(true);
                UiComponents.runAsync(() -> api.createStudent(payload), created -> {
                    saveBtn.setDisable(false);
                    UiComponents.showInfo("Student Registered!",
                            "Assigned Admission No.: " + UiComponents.firstText(created, "admissionNumber"));
                    loadStudentsInto(host, searchField.getText());
                }, err -> {
                    saveBtn.setDisable(false);
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText(err.getMessage());
                });
            });

            VBox formBody = new VBox(10,
                    UiComponents.formField("First Name *", firstField),
                    UiComponents.formField("Last Name *", lastField),
                    UiComponents.formField("Gender", genderBox),
                    UiComponents.formField("Guardian Name", guardianField),
                    UiComponents.formField("Guardian Phone", guardianPhoneField),
                    feedback,
                    saveBtn
            );
            VBox formCard = UiComponents.glassCard("➕ Register New Student", formBody);
            formCard.setPrefWidth(300);
            formCard.setMinWidth(275);

            page.getChildren().add(new HBox(14, listCard, formCard));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load students", ex)));
    }

    public Node buildTeachersView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading teachers..."));
        loadTeachersInto(host, "");
        return host;
    }

    private void loadTeachersInto(StackPane host, String searchTerm) {
        UiComponents.runAsync(() -> api.listTeachers(searchTerm, 50), pageData -> {
            List<JsonNode> teachers = UiComponents.extractList(pageData);
            long totalTeachers = UiComponents.extractTotalCount(pageData);
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Teacher Management (" + totalTeachers + ")",
                    "Register teaching staff, track departments, and provision Teacher Portal logins."
            ));

            TextField searchField = new TextField(searchTerm);
            searchField.setPromptText("Search by name, staff ID, or department...");
            searchField.setPrefWidth(240);
            Button searchBtn = new Button("Search");
            searchBtn.getStyleClass().add("btn-primary");
            searchBtn.setOnAction(e -> loadTeachersInto(host, searchField.getText()));
            searchField.setOnAction(e -> loadTeachersInto(host, searchField.getText()));

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Staff ID", n -> UiComponents.firstText(n, "staffNumber"), 115),
                    new UiComponents.ColumnSpec("Full Name", n -> UiComponents.firstText(n, "firstName") + " " + UiComponents.firstText(n, "lastName"), 155),
                    new UiComponents.ColumnSpec("Department", n -> UiComponents.firstText(n, "department"), 115),
                    new UiComponents.ColumnSpec("Qualification", n -> UiComponents.firstText(n, "qualification"), 125),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "employmentStatus"), 85),
                    new UiComponents.ColumnSpec("Portal Login", n -> n.path("portalAccountLinked").asBoolean(false) ? "✅ Linked" : "Not linked", 95)
            ), teachers, "No teachers registered yet.");

            Button portalBtn = new Button("🔑 Portal Login");
            portalBtn.getStyleClass().add("btn-outline");
            portalBtn.setOnAction(e -> {
                JsonNode sel = table.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a Teacher", "Click a teacher row in the table first to manage their portal login.");
                    return;
                }
                String fullName = (UiComponents.firstText(sel, "firstName") + " " + UiComponents.firstText(sel, "lastName")).trim();
                PortalAccountDialogHelper.open(
                        api,
                        "TEACHER",
                        UiComponents.firstText(sel, "id"),
                        fullName,
                        UiComponents.firstText(sel, "staffNumber"),
                        UiComponents.firstText(sel, "email"),
                        () -> loadTeachersInto(host, searchField.getText())
                );
            });

            javafx.scene.layout.Region spacer = new javafx.scene.layout.Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox toolbar = new HBox(8, searchField, searchBtn, spacer, portalBtn);
            toolbar.setAlignment(Pos.CENTER_LEFT);

            VBox listCard = UiComponents.glassCard("👨‍🏫 Teaching Staff", new VBox(10, toolbar, table));
            HBox.setHgrow(listCard, Priority.ALWAYS);

            TextField firstField = new TextField();
            TextField lastField = new TextField();
            TextField deptField = new TextField();
            deptField.setPromptText("e.g. Mathematics");
            TextField qualField = new TextField();
            qualField.setPromptText("e.g. B.Sc. Education");
            TextField emailField = new TextField();
            Label feedback = new Label();

            Button saveBtn = new Button("✔ Save Teacher");
            saveBtn.getStyleClass().add("btn-success");
            saveBtn.setMaxWidth(Double.MAX_VALUE);
            saveBtn.setOnAction(e -> {
                if (firstField.getText().isBlank() || lastField.getText().isBlank()) {
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText("First Name and Last Name are required.");
                    return;
                }
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("firstName", firstField.getText().trim());
                payload.put("lastName", lastField.getText().trim());
                if (!deptField.getText().isBlank()) payload.put("department", deptField.getText().trim());
                if (!qualField.getText().isBlank()) payload.put("qualification", qualField.getText().trim());
                if (!emailField.getText().isBlank()) payload.put("email", emailField.getText().trim());

                saveBtn.setDisable(true);
                UiComponents.runAsync(() -> api.createTeacher(payload), created -> {
                    saveBtn.setDisable(false);
                    UiComponents.showInfo("Teacher Registered!",
                            "Assigned Staff ID: " + UiComponents.firstText(created, "staffNumber"));
                    loadTeachersInto(host, searchTerm);
                }, err -> {
                    saveBtn.setDisable(false);
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText(err.getMessage());
                });
            });

            VBox formBody = new VBox(10,
                    UiComponents.formField("First Name *", firstField),
                    UiComponents.formField("Last Name *", lastField),
                    UiComponents.formField("Department", deptField),
                    UiComponents.formField("Qualification", qualField),
                    UiComponents.formField("Email", emailField),
                    feedback,
                    saveBtn
            );
            VBox formCard = UiComponents.glassCard("➕ Add New Teacher", formBody);
            formCard.setPrefWidth(300);
            formCard.setMinWidth(275);

            page.getChildren().add(new HBox(14, listCard, formCard));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load teachers", ex)));
    }

    public Node buildClassesView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading classes & academic units..."));
        loadClassesInto(host);
        return host;
    }

    private void loadClassesInto(StackPane host) {
        UiComponents.runAsync(() -> UiComponents.extractList(api.listAcademicUnits()), units -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Classes & Academic Units (" + units.size() + ")",
                    "Organize classes, streams, departments, faculties, and capacities."
            ));

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Code", n -> UiComponents.firstText(n, "unitCode"), 95),
                    new UiComponents.ColumnSpec("Name", n -> UiComponents.firstText(n, "unitName"), 170),
                    new UiComponents.ColumnSpec("Type", n -> UiComponents.firstText(n, "unitType"), 110),
                    new UiComponents.ColumnSpec("Stream", n -> UiComponents.firstText(n, "streamName"), 80),
                    new UiComponents.ColumnSpec("Capacity", n -> UiComponents.firstText(n, "capacity"), 80),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 90)
            ), units, "No classes created yet.");

            VBox listCard = UiComponents.glassCard("🏛️ Academic Units", table);
            HBox.setHgrow(listCard, Priority.ALWAYS);

            TextField codeField = new TextField();
            codeField.setPromptText("e.g. S2-A");
            TextField nameField = new TextField();
            nameField.setPromptText("e.g. Senior Two");
            ComboBox<String> typeBox = new ComboBox<>(FXCollections.observableArrayList("CLASS", "STREAM", "DEPARTMENT", "PROGRAMME"));
            typeBox.setValue("CLASS");
            typeBox.setMaxWidth(Double.MAX_VALUE);
            TextField streamField = new TextField();
            streamField.setPromptText("A");
            TextField capField = new TextField("45");
            Label feedback = new Label();

            Button saveBtn = new Button("✔ Save Class");
            saveBtn.getStyleClass().add("btn-success");
            saveBtn.setMaxWidth(Double.MAX_VALUE);
            saveBtn.setOnAction(e -> {
                if (codeField.getText().isBlank() || nameField.getText().isBlank()) {
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText("Class Code and Class Name are required.");
                    return;
                }
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("unitCode", codeField.getText().trim());
                payload.put("unitName", nameField.getText().trim());
                payload.put("unitType", typeBox.getValue());
                if (!streamField.getText().isBlank()) payload.put("streamName", streamField.getText().trim());
                try {
                    payload.put("capacity", Integer.parseInt(capField.getText().trim()));
                } catch (NumberFormatException ignored) {
                    payload.put("capacity", 45);
                }

                saveBtn.setDisable(true);
                UiComponents.runAsync(() -> api.createAcademicUnit(payload), created -> {
                    saveBtn.setDisable(false);
                    UiComponents.showInfo("Class Created", "Added " + UiComponents.firstText(created, "unitName"));
                    loadClassesInto(host);
                }, err -> {
                    saveBtn.setDisable(false);
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText(err.getMessage());
                });
            });

            VBox formCard = UiComponents.glassCard("➕ Add New Class", new VBox(10,
                    UiComponents.formField("Class Code *", codeField),
                    UiComponents.formField("Class Name *", nameField),
                    UiComponents.formField("Unit Type", typeBox),
                    UiComponents.formField("Stream", streamField),
                    UiComponents.formField("Capacity", capField),
                    feedback,
                    saveBtn
            ));
            formCard.setPrefWidth(300);
            formCard.setMinWidth(275);

            page.getChildren().add(new HBox(14, listCard, formCard));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load classes", ex)));
    }

    public Node buildSubjectsView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading subjects..."));
        loadSubjectsInto(host);
        return host;
    }

    private void loadSubjectsInto(StackPane host) {
        UiComponents.runAsync(() -> UiComponents.extractList(api.listSubjects()), subjects -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Subject Management (" + subjects.size() + ")",
                    "Configure school subjects and CA / Exam weighting percentages (must total 100%)."
            ));

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Code", n -> UiComponents.firstText(n, "subjectCode"), 95),
                    new UiComponents.ColumnSpec("Subject Name", n -> UiComponents.firstText(n, "subjectName"), 170),
                    new UiComponents.ColumnSpec("Category", n -> UiComponents.firstText(n, "category"), 100),
                    new UiComponents.ColumnSpec("CA / Exam %", n -> UiComponents.firstText(n, "caWeightPercentage") + "% / " + UiComponents.firstText(n, "examWeightPercentage") + "%", 110),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 90)
            ), subjects, "No subjects configured yet.");

            VBox listCard = UiComponents.glassCard("📚 Subjects List", table);
            HBox.setHgrow(listCard, Priority.ALWAYS);

            TextField codeField = new TextField();
            codeField.setPromptText("e.g. MAT-101");
            TextField nameField = new TextField();
            nameField.setPromptText("e.g. Mathematics");
            ComboBox<String> catBox = new ComboBox<>(FXCollections.observableArrayList("CORE", "ELECTIVE", "OPTIONAL"));
            catBox.setValue("CORE");
            catBox.setMaxWidth(Double.MAX_VALUE);
            TextField caField = new TextField("40");
            TextField examField = new TextField("60");
            Label feedback = new Label();

            Button saveBtn = new Button("✔ Save Subject");
            saveBtn.getStyleClass().add("btn-success");
            saveBtn.setMaxWidth(Double.MAX_VALUE);
            saveBtn.setOnAction(e -> {
                try {
                    int ca = Integer.parseInt(caField.getText().trim());
                    int ex = Integer.parseInt(examField.getText().trim());
                    if (ca + ex != 100) {
                        feedback.getStyleClass().setAll("error-label");
                        feedback.setText("CA % + Exam % must equal 100.");
                        return;
                    }
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("subjectCode", codeField.getText().trim());
                    payload.put("subjectName", nameField.getText().trim());
                    payload.put("category", catBox.getValue());
                    payload.put("caWeightPercentage", ca);
                    payload.put("examWeightPercentage", ex);

                    saveBtn.setDisable(true);
                    UiComponents.runAsync(() -> api.createSubject(payload), created -> {
                        saveBtn.setDisable(false);
                        UiComponents.showInfo("Subject Created", UiComponents.firstText(created, "subjectName") + " added.");
                        loadSubjectsInto(host);
                    }, err -> {
                        saveBtn.setDisable(false);
                        feedback.getStyleClass().setAll("error-label");
                        feedback.setText(err.getMessage());
                    });
                } catch (NumberFormatException nfe) {
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText("CA and Exam weights must be numbers.");
                }
            });

            VBox formCard = UiComponents.glassCard("➕ Add New Subject", new VBox(10,
                    UiComponents.formField("Subject Code *", codeField),
                    UiComponents.formField("Subject Name *", nameField),
                    UiComponents.formField("Category", catBox),
                    UiComponents.formField("CA Weight (%)", caField),
                    UiComponents.formField("Exam Weight (%)", examField),
                    feedback,
                    saveBtn
            ));
            formCard.setPrefWidth(300);
            formCard.setMinWidth(275);

            page.getChildren().add(new HBox(14, listCard, formCard));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load subjects", ex)));
    }

    public Node buildFinanceView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading UGX finance summary..."));
        UiComponents.runAsync(api::getFinanceSummary, fin -> {
            String curr = UiComponents.firstText(fin, "currencyCode");
            VBox page = new VBox(16);
            page.getChildren().add(UiComponents.heroBanner(
                    "School Finance (" + curr + ")",
                    "Track fee collection, pending balances, expenses, and net institutional balance."
            ));

            HBox kpis = new HBox(14,
                    UiComponents.glossyKpiCard("💵", UiComponents.formatMoney(fin.path("totalIncome"), curr), "Total Collected", null, "kpi-green", null),
                    UiComponents.glossyKpiCard("🧾", UiComponents.formatMoney(fin.path("pendingFees"), curr), "Pending Fees", null, "kpi-red", null),
                    UiComponents.glossyKpiCard("📉", UiComponents.formatMoney(fin.path("totalExpenses"), curr), "Total Expenses", null, "kpi-amber", null),
                    UiComponents.glossyKpiCard("🏦", UiComponents.formatMoney(fin.path("netBalance"), curr), "Net Balance", null, "kpi-blue", null)
            );

            Label rate = new Label("Fee Collection Rate: " + UiComponents.firstText(fin, "collectionRatePercent") + "%");
            rate.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #0d47a1;");
            Label note = new Label("All fee receipts and student invoices are strictly isolated to " + schoolName + " via PostgreSQL Row-Level Security.");
            note.getStyleClass().add("muted-label");

            page.getChildren().addAll(kpis, UiComponents.glassCard("📊 Financial Overview", new VBox(8, rate, note)));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load finance summary", ex)));
        return host;
    }

    public Node buildLibraryView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading library catalog..."));
        UiComponents.runAsync(() -> UiComponents.extractList(api.listLibraryResources()), resources -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Physical & Digital Library (" + resources.size() + ")",
                    "Browse textbooks, eBooks, copy availability, and shelf locations."
            ));

            TableView<JsonNode> table = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Title", n -> UiComponents.firstText(n, "title"), 200),
                    new UiComponents.ColumnSpec("Author", n -> UiComponents.firstText(n, "author"), 140),
                    new UiComponents.ColumnSpec("Type", n -> UiComponents.firstText(n, "resourceType"), 100),
                    new UiComponents.ColumnSpec("Copies", n -> UiComponents.firstText(n, "availableCopies") + " / " + UiComponents.firstText(n, "totalCopies"), 90),
                    new UiComponents.ColumnSpec("Shelf", n -> UiComponents.firstText(n, "shelfLocation"), 100),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 90)
            ), resources, "No library books or digital resources added yet.");

            page.getChildren().add(UiComponents.glassCard("📖 Library Catalog", table));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load library catalog", ex)));
        return host;
    }

    public Node buildSupportView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading announcements & support ticket history..."));
        loadSupportInto(host);
        return host;
    }

    private void loadSupportInto(StackPane host) {
        record SupportBundle(List<JsonNode> notifications, List<JsonNode> tickets) {}

        UiComponents.runAsync(() -> {
            List<JsonNode> notices = UiComponents.extractList(api.listNotifications());
            List<JsonNode> tickets = UiComponents.extractList(api.listSupportTickets());
            return new SupportBundle(notices, tickets);
        }, bundle -> {
            VBox page = new VBox(14);
            page.getChildren().add(UiComponents.heroBanner(
                    "Announcements & Support",
                    "Broadcast school-wide announcements, review sent notices, and track your school's support tickets."
            ));

            // Announcement Form
            TextField annTitle = new TextField();
            annTitle.setPromptText("e.g. Term 1 Mid-Term Exams Schedule");
            TextArea annMsg = new TextArea();
            annMsg.setPrefRowCount(3);
            ComboBox<String> audienceBox = new ComboBox<>(FXCollections.observableArrayList("ALL_SCHOOL", "TEACHERS", "STUDENTS"));
            audienceBox.setValue("ALL_SCHOOL");
            audienceBox.setMaxWidth(Double.MAX_VALUE);
            Label annFeedback = new Label();
            Button sendAnnBtn = new Button("📢 Broadcast Announcement");
            sendAnnBtn.getStyleClass().add("btn-primary");
            sendAnnBtn.setOnAction(e -> {
                if (annTitle.getText().isBlank() || annMsg.getText().isBlank()) {
                    annFeedback.getStyleClass().setAll("error-label");
                    annFeedback.setText("Title and message are required.");
                    return;
                }
                Map<String, Object> payload = Map.of(
                        "title", annTitle.getText().trim(),
                        "message", annMsg.getText().trim(),
                        "targetAudience", audienceBox.getValue(),
                        "notificationType", "ANNOUNCEMENT",
                        "priority", "NORMAL"
                );
                sendAnnBtn.setDisable(true);
                UiComponents.runAsync(() -> api.createAnnouncement(payload), ok -> {
                    sendAnnBtn.setDisable(false);
                    UiComponents.showInfo("Announcement Sent", "School announcement published successfully.");
                    loadSupportInto(host);
                }, err -> {
                    sendAnnBtn.setDisable(false);
                    annFeedback.getStyleClass().setAll("error-label");
                    annFeedback.setText(err.getMessage());
                });
            });

            VBox annCard = UiComponents.glassCard("📢 School Announcement", new VBox(10,
                    UiComponents.formField("Title *", annTitle),
                    UiComponents.formField("Target Audience", audienceBox),
                    UiComponents.formField("Message *", annMsg),
                    annFeedback,
                    sendAnnBtn
            ));
            HBox.setHgrow(annCard, Priority.ALWAYS);

            // Support Ticket Form
            TextField tSubject = new TextField();
            tSubject.setPromptText("Brief summary of the issue");
            ComboBox<String> tCat = new ComboBox<>(FXCollections.observableArrayList("TECHNICAL", "BILLING", "ACADEMIC", "GENERAL"));
            tCat.setValue("TECHNICAL");
            tCat.setMaxWidth(Double.MAX_VALUE);
            ComboBox<String> tPrio = new ComboBox<>(FXCollections.observableArrayList("LOW", "NORMAL", "HIGH", "URGENT"));
            tPrio.setValue("NORMAL");
            tPrio.setMaxWidth(Double.MAX_VALUE);
            TextArea tDesc = new TextArea();
            tDesc.setPrefRowCount(3);
            Label tFeedback = new Label();
            Button sendTicketBtn = new Button("🎫 Submit Support Ticket");
            sendTicketBtn.getStyleClass().add("btn-danger");
            sendTicketBtn.setOnAction(e -> {
                if (tSubject.getText().isBlank() || tDesc.getText().isBlank()) {
                    tFeedback.getStyleClass().setAll("error-label");
                    tFeedback.setText("Subject and description are required.");
                    return;
                }
                Map<String, Object> payload = Map.of(
                        "subject", tSubject.getText().trim(),
                        "category", tCat.getValue(),
                        "priority", tPrio.getValue(),
                        "description", tDesc.getText().trim()
                );
                sendTicketBtn.setDisable(true);
                UiComponents.runAsync(() -> api.createSupportTicket(payload), created -> {
                    sendTicketBtn.setDisable(false);
                    UiComponents.showInfo("Ticket Submitted",
                            "Reference: " + UiComponents.firstText(created, "referenceNumber"));
                    loadSupportInto(host);
                }, err -> {
                    sendTicketBtn.setDisable(false);
                    tFeedback.getStyleClass().setAll("error-label");
                    tFeedback.setText(err.getMessage());
                });
            });

            VBox ticketCard = UiComponents.glassCard("🎧 Open Support Ticket", new VBox(10,
                    UiComponents.formField("Subject *", tSubject),
                    UiComponents.formField("Category", tCat),
                    UiComponents.formField("Priority", tPrio),
                    UiComponents.formField("Description *", tDesc),
                    tFeedback,
                    sendTicketBtn
            ));
            HBox.setHgrow(ticketCard, Priority.ALWAYS);

            TableView<JsonNode> noticesTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Title", n -> UiComponents.firstText(n, "title"), 170),
                    new UiComponents.ColumnSpec("Audience", n -> UiComponents.firstText(n, "targetAudience"), 95),
                    new UiComponents.ColumnSpec("Priority", n -> UiComponents.firstText(n, "priority"), 85),
                    new UiComponents.ColumnSpec("Message", n -> UiComponents.firstText(n, "message"), 240),
                    new UiComponents.ColumnSpec("Sent At", n -> UiComponents.shortTimestamp(UiComponents.firstText(n, "createdAt")), 140)
            ), bundle.notifications(), "No announcements sent yet.");

            TableView<JsonNode> ticketsTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Reference", n -> UiComponents.firstText(n, "referenceNumber"), 120),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subject"), 190),
                    new UiComponents.ColumnSpec("Category", n -> UiComponents.firstText(n, "category"), 100),
                    new UiComponents.ColumnSpec("Priority", n -> UiComponents.firstText(n, "priority"), 85),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 100),
                    new UiComponents.ColumnSpec("Resolution", n -> UiComponents.firstText(n, "resolutionNotes"), 170)
            ), bundle.tickets(), "No support tickets submitted yet.");

            page.getChildren().addAll(
                    new HBox(14, annCard, ticketCard),
                    UiComponents.glassCard("📋 Sent Announcements (" + bundle.notifications().size() + ")", noticesTable),
                    UiComponents.glassCard("🎫 School Support Ticket History (" + bundle.tickets().size() + ")", ticketsTable)
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load notices and support history", ex)));
    }

    public Node buildBillingView() {
        StackPane host = new StackPane();
        loadBillingInto(host);
        return host;
    }

    private void loadBillingInto(StackPane host) {
        host.getChildren().setAll(UiComponents.loadingBox("Loading STAR PLATFORM subscription & billing..."));
        UiComponents.runAsync(api::getSchoolBillingOverview, data -> {
            VBox page = new VBox(16);
            JsonNode sub = data.path("currentSubscription");
            JsonNode ent = data.path("entitlements");
            String activePlan = !sub.isMissingNode() && !sub.isNull()
                    ? UiComponents.firstText(sub, "planName", "planCode")
                    : UiComponents.firstText(ent, "effectivePlanName", "effectivePlanCode");
            String endsAt = (!sub.isMissingNode() && !sub.isNull() && !sub.path("endsAt").isNull())
                    ? UiComponents.shortTimestamp(sub.path("endsAt").asText(""))
                    : "Free Tier";
            String curr = UiComponents.firstText(data, "currencyCode");
            if ("-".equals(curr)) curr = "UGX";
            List<JsonNode> plans = UiComponents.extractList(data.path("availablePlans"));
            List<JsonNode> payments = UiComponents.extractList(data.path("payments"));

            page.getChildren().add(UiComponents.heroBanner(
                    "Subscription & Billing — STAR PLATFORM",
                    "View your active STAR PLATFORM plan, renew or upgrade in UGX, and download official receipts."
            ));

            HBox kpis = new HBox(14,
                    UiComponents.glossyKpiCard("👑", activePlan, "Active Plan", null, "kpi-blue", null),
                    UiComponents.glossyKpiCard("📅", endsAt, "Valid Until", null, "kpi-red", null),
                    UiComponents.glossyKpiCard("💰", UiComponents.formatMoney(data.path("totalPaidUgx"), curr), "Total Paid to STAR PLATFORM", null, "kpi-green", null)
            );
            page.getChildren().add(kpis);

            final String currency = curr;
            TableView<JsonNode> plansTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Code", n -> UiComponents.firstText(n, "planCode"), 110),
                    new UiComponents.ColumnSpec("Plan Name", n -> UiComponents.firstText(n, "planName"), 150),
                    new UiComponents.ColumnSpec("Interval", n -> UiComponents.firstText(n, "billingInterval"), 100),
                    new UiComponents.ColumnSpec("Price", n -> UiComponents.formatMoney(n.path("priceAmount"), currency), 130)
            ), plans, "No subscription plans available yet.");

            // Checkout form
            List<JsonNode> paidPlans = plans.stream()
                    .filter(p -> p.path("priceAmount").asDouble(0) > 0 && !"FREE".equalsIgnoreCase(p.path("billingInterval").asText()))
                    .toList();
            ComboBox<String> planBox = new ComboBox<>(FXCollections.observableArrayList(
                    paidPlans.stream().map(p -> p.path("planCode").asText()).toList()));
            if (!paidPlans.isEmpty()) planBox.setValue(paidPlans.get(0).path("planCode").asText());
            planBox.setMaxWidth(Double.MAX_VALUE);

            ComboBox<Integer> periodsBox = new ComboBox<>(FXCollections.observableArrayList(1, 2, 3, 6, 12));
            periodsBox.setValue(1);
            periodsBox.setMaxWidth(Double.MAX_VALUE);

            ComboBox<String> methodBox = new ComboBox<>(FXCollections.observableArrayList(
                    "MTN_MOMO", "AIRTEL_MONEY", "CARD", "BANK_TRANSFER"));
            methodBox.setValue("MTN_MOMO");
            methodBox.setMaxWidth(Double.MAX_VALUE);

            TextField phoneField = new TextField();
            phoneField.setPromptText("+256 772 000 000");
            TextField notesField = new TextField();
            notesField.setPromptText("Optional payment note");
            Label feedback = new Label();
            feedback.setWrapText(true);

            final String[] idempKey = {"dsksub-" + java.util.UUID.randomUUID()};
            planBox.setOnAction(ev -> idempKey[0] = "dsksub-" + java.util.UUID.randomUUID());
            periodsBox.setOnAction(ev -> idempKey[0] = "dsksub-" + java.util.UUID.randomUUID());

            Button payBtn = new Button("💳 Pay Subscription Now");
            payBtn.getStyleClass().add("btn-primary");
            payBtn.setDisable(paidPlans.isEmpty());
            payBtn.setOnAction(ev -> {
                if (planBox.getValue() == null || planBox.getValue().isBlank()) {
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText("Select a paid UGX subscription plan.");
                    return;
                }
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("planCode", planBox.getValue());
                payload.put("billingPeriods", periodsBox.getValue());
                payload.put("paymentMethod", methodBox.getValue());
                if (!phoneField.getText().isBlank()) payload.put("payerPhone", phoneField.getText().trim());
                if (!notesField.getText().isBlank()) payload.put("notes", notesField.getText().trim());
                payload.put("idempotencyKey", idempKey[0]);

                payBtn.setDisable(true);
                UiComponents.runAsync(() -> api.checkoutSubscription(payload), res -> {
                    payBtn.setDisable(false);
                    idempKey[0] = "dsksub-" + java.util.UUID.randomUUID();
                    String recNo = UiComponents.firstText(res.path("payment"), "receiptNumber");
                    UiComponents.showInfo("Subscription Activated",
                            "STAR PLATFORM subscription payment succeeded! Receipt: " + recNo);
                    loadBillingInto(host);
                }, err -> {
                    payBtn.setDisable(false);
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText(err.getMessage());
                });
            });

            VBox plansCard = UiComponents.glassCard("1. Available Plans (" + plans.size() + ")", plansTable);
            HBox.setHgrow(plansCard, Priority.ALWAYS);
            VBox checkoutCard = UiComponents.glassCard("2. Pay Subscription Now (UGX)", new VBox(8,
                    UiComponents.formField("Plan *", planBox),
                    UiComponents.formField("Billing Periods", periodsBox),
                    UiComponents.formField("Payment Method *", methodBox),
                    UiComponents.formField("Payer Phone", phoneField),
                    UiComponents.formField("Notes", notesField),
                    feedback,
                    payBtn
            ));
            checkoutCard.setMinWidth(320);

            TableView<JsonNode> historyTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Receipt No.", n -> UiComponents.firstText(n, "receiptNumber"), 150),
                    new UiComponents.ColumnSpec("Plan", n -> UiComponents.firstText(n, "planName", "planCode"), 130),
                    new UiComponents.ColumnSpec("Amount", n -> UiComponents.formatMoney(n.path("amountUgx"), currency), 120),
                    new UiComponents.ColumnSpec("Method", n -> UiComponents.firstText(n, "paymentMethod"), 115),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "paymentStatus"), 95),
                    new UiComponents.ColumnSpec("Paid On", n -> UiComponents.shortTimestamp(UiComponents.firstText(n, "paidAt")), 140)
            ), payments, "No subscription payments recorded yet.");

            Button dlReceiptBtn = new Button("📄 Download Selected Subscription Receipt PDF");
            dlReceiptBtn.getStyleClass().add("btn-primary");
            dlReceiptBtn.setOnAction(ev -> {
                JsonNode sel = historyTable.getSelectionModel().getSelectedItem();
                if (sel == null) {
                    UiComponents.showInfo("Select a Receipt", "Please click a subscription payment row first.");
                    return;
                }
                String payId = UiComponents.firstText(sel, "id");
                dlReceiptBtn.setDisable(true);
                UiComponents.runAsync(() -> api.downloadSubscriptionReceiptPdf(payId), doc -> {
                    dlReceiptBtn.setDisable(false);
                    UiComponents.savePdfWithChooser(host.getScene() != null ? host.getScene().getWindow() : null,
                            doc.bytes(), doc.filename());
                }, err -> {
                    dlReceiptBtn.setDisable(false);
                    UiComponents.showError("Receipt Download Failed", err.getMessage());
                });
            });

            page.getChildren().addAll(
                    new HBox(14, plansCard, checkoutCard),
                    UiComponents.glassCard("3. Subscription Payment History (" + payments.size() + ")", new VBox(10, dlReceiptBtn, historyTable))
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load subscription billing", ex)));
    }

    private Node errorCard(String title, Throwable ex) {
        Label msg = new Label(ex.getMessage() != null ? ex.getMessage() : "Unexpected error communicating with backend.");
        msg.getStyleClass().add("error-label");
        msg.setWrapText(true);
        Button retry = new Button("Retry");
        retry.getStyleClass().add("btn-primary");
        retry.setOnAction(e -> navigate.accept("sch-dashboard"));
        return UiComponents.glassCard("⚠️ " + title, new VBox(10, msg, retry));
    }
}
