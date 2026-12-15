package com.starplatform.desktop.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.starplatform.desktop.api.StarApiClient;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Strictly teacher-scoped JavaFX Desktop Portal.
 * Consumes ONLY /api/v1/portal/teacher/me* where teacher identity is derived
 * exclusively from the authenticated JWT principal on the backend.
 */
public class TeacherPortalPaneFactory {

    private static final List<String> SESSION_TYPES = List.of("CLASS", "SUBJECT", "PRACTICAL", "MORNING", "AFTERNOON");
    private static final List<String> ATTENDANCE_STATUSES = List.of("PRESENT", "ABSENT", "LATE", "EXCUSED");

    private final StarApiClient api;
    private final String schoolName;
    private final Consumer<String> navigate;

    public TeacherPortalPaneFactory(StarApiClient api, String schoolName, Consumer<String> navigate) {
        this.api = api;
        this.schoolName = (schoolName == null || schoolName.isBlank()) ? "Registered School" : schoolName;
        this.navigate = navigate;
    }

    private record SelectOption(String id, String label, JsonNode payload) {
        @Override
        public String toString() {
            return label;
        }
    }

    public Node buildOverview() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading your Teacher Portal workspace..."));
        UiComponents.runAsync(api::getTeacherPortalOverview, data -> {
            JsonNode teacher = data.path("teacher");
            String fullName = (UiComponents.firstText(teacher, "firstName") + " " + UiComponents.firstText(teacher, "lastName")).trim();
            String staffNo = UiComponents.firstText(teacher, "staffNumber");
            String dept = UiComponents.firstText(teacher, "department");

            List<JsonNode> assignments = UiComponents.extractList(data.path("assignments"));
            List<JsonNode> students = UiComponents.extractList(data.path("students"));
            List<JsonNode> sessions = UiComponents.extractList(data.path("attendanceSessions"));
            List<JsonNode> performance = UiComponents.extractList(data.path("classPerformance"));

            Button takeAttBtn = new Button("📋 Take Attendance");
            takeAttBtn.getStyleClass().add("btn-primary");
            takeAttBtn.setOnAction(e -> navigate.accept("tea-attendance"));

            Button enterMarksBtn = new Button("📝 Enter Marks");
            enterMarksBtn.getStyleClass().add("btn-outline");
            enterMarksBtn.setOnAction(e -> navigate.accept("tea-marks"));

            HBox welcome = UiComponents.welcomeBanner(
                    "👨‍🏫",
                    "Welcome, " + fullName + "!",
                    schoolName + "  •  Staff ID: " + staffNo + "  •  Department: " + dept,
                    takeAttBtn, enterMarksBtn
            );

            HBox kpiRow = new HBox(14,
                    UiComponents.glossyKpiCard("🏛️", String.valueOf(assignments.size()), "Assigned Classes",
                            "View Roster →", "kpi-blue", () -> navigate.accept("tea-attendance")),
                    UiComponents.glossyKpiCard("🎓", String.valueOf(students.size()), "My Students",
                            "Take Roll Call →", "kpi-red", () -> navigate.accept("tea-attendance")),
                    UiComponents.glossyKpiCard("📋", String.valueOf(sessions.size()), "Attendance Sessions",
                            "Attendance History →", "kpi-blue", () -> navigate.accept("tea-attendance")),
                    UiComponents.glossyKpiCard("📊", String.valueOf(performance.size()), "Graded Records",
                            "Enter Marks →", "kpi-red", () -> navigate.accept("tea-marks"))
            );

            TableView<JsonNode> assignTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Class", n -> UiComponents.firstText(n, "unitName") + " (" + UiComponents.firstText(n, "unitCode") + ")", 165),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subjectName") + " [" + UiComponents.firstText(n, "subjectCode") + "]", 175),
                    new UiComponents.ColumnSpec("Academic Year", n -> UiComponents.firstText(n, "yearName"), 115),
                    new UiComponents.ColumnSpec("Enrolled", n -> UiComponents.firstText(n, "enrolledStudentCount"), 80),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 90)
            ), assignments, "No teaching assignments linked to your account yet.");

            TableView<JsonNode> perfTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Student", n -> UiComponents.firstText(n, "studentName"), 155),
                    new UiComponents.ColumnSpec("Class", n -> UiComponents.firstText(n, "unitLabel"), 110),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subjectName"), 135),
                    new UiComponents.ColumnSpec("Score", n -> UiComponents.firstText(n, "totalScore"), 75),
                    new UiComponents.ColumnSpec("Grade", n -> UiComponents.firstText(n, "gradeLabel"), 70),
                    new UiComponents.ColumnSpec("Result", n -> UiComponents.firstText(n, "passStatus"), 80)
            ), performance, "No calculated class performance results available yet.");

            VBox page = new VBox(16,
                    welcome,
                    kpiRow,
                    UiComponents.glassCard("📚 My Teaching Assignments (" + assignments.size() + ")", assignTable),
                    UiComponents.glassCard("📈 Recent Class Performance (" + performance.size() + ")", perfTable)
            );
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load Teacher Portal", ex)));
        return host;
    }

    public Node buildAttendanceView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading assigned classes & attendance register..."));
        loadAttendanceInto(host);
        return host;
    }

    private void loadAttendanceInto(StackPane host) {
        UiComponents.runAsync(api::getTeacherPortalOverview, data -> {
            List<JsonNode> assignments = UiComponents.extractList(data.path("assignments"));
            List<JsonNode> allStudents = UiComponents.extractList(data.path("students"));
            List<JsonNode> sessions = UiComponents.extractList(data.path("attendanceSessions"));

            VBox page = new VBox(16);
            page.getChildren().add(UiComponents.heroBanner(
                    "Teacher Attendance Register",
                    "Mark daily attendance strictly for classes assigned to your teaching profile."
            ));

            ComboBox<SelectOption> assignBox = new ComboBox<>();
            assignBox.setMaxWidth(Double.MAX_VALUE);
            for (JsonNode a : assignments) {
                String label = UiComponents.firstText(a, "unitName") + " — " + UiComponents.firstText(a, "subjectName")
                        + " (" + UiComponents.firstText(a, "yearName") + ")";
                assignBox.getItems().add(new SelectOption(UiComponents.firstText(a, "id"), label, a));
            }
            if (!assignBox.getItems().isEmpty()) {
                assignBox.setValue(assignBox.getItems().get(0));
            }

            DatePicker datePicker = new DatePicker(LocalDate.now());
            datePicker.setMaxWidth(Double.MAX_VALUE);

            ComboBox<String> sessionTypeBox = new ComboBox<>(FXCollections.observableArrayList(SESSION_TYPES));
            sessionTypeBox.setValue("SUBJECT");
            sessionTypeBox.setMaxWidth(Double.MAX_VALUE);

            VBox rosterBox = new VBox(8);
            Map<String, ComboBox<String>> studentStatusControls = new LinkedHashMap<>();
            Map<String, TextField> studentRemarkControls = new LinkedHashMap<>();

            Runnable rebuildRoster = () -> {
                rosterBox.getChildren().clear();
                studentStatusControls.clear();
                studentRemarkControls.clear();
                SelectOption selected = assignBox.getValue();
                if (selected == null) {
                    Label empty = new Label("No assigned classes available for attendance.");
                    empty.getStyleClass().add("muted-label");
                    rosterBox.getChildren().add(empty);
                    return;
                }
                String unitId = UiComponents.firstText(selected.payload(), "academicUnitId");
                String yearId = UiComponents.firstText(selected.payload(), "academicYearId");

                List<JsonNode> classStudents = allStudents.stream()
                        .filter(s -> unitId.equals(UiComponents.firstText(s, "academicUnitId"))
                                && ("-".equals(yearId) || yearId.equals(UiComponents.firstText(s, "academicYearId"))))
                        .toList();

                if (classStudents.isEmpty()) {
                    Label empty = new Label("No enrolled students found in this assigned class.");
                    empty.getStyleClass().add("muted-label");
                    rosterBox.getChildren().add(empty);
                    return;
                }

                for (JsonNode st : classStudents) {
                    String stId = UiComponents.firstText(st, "studentId");
                    String name = UiComponents.firstText(st, "firstName") + " " + UiComponents.firstText(st, "lastName");
                    String adm = UiComponents.firstText(st, "admissionNumber");

                    Label nameLbl = new Label(name + " (" + adm + ")");
                    nameLbl.getStyleClass().add("activity-title");
                    nameLbl.setPrefWidth(260);

                    ComboBox<String> statusBox = new ComboBox<>(FXCollections.observableArrayList(ATTENDANCE_STATUSES));
                    statusBox.setValue("PRESENT");
                    statusBox.setPrefWidth(125);
                    studentStatusControls.put(stId, statusBox);

                    TextField remarkField = new TextField();
                    remarkField.setPromptText("Optional remark...");
                    HBox.setHgrow(remarkField, Priority.ALWAYS);
                    studentRemarkControls.put(stId, remarkField);

                    HBox row = new HBox(10, nameLbl, statusBox, remarkField);
                    row.setAlignment(Pos.CENTER_LEFT);
                    row.getStyleClass().add("activity-row");
                    rosterBox.getChildren().add(row);
                }
            };

            assignBox.valueProperty().addListener((o, a, b) -> rebuildRoster.run());
            rebuildRoster.run();

            Label feedback = new Label();
            Button saveBtn = new Button("✔ Save Attendance Session");
            saveBtn.getStyleClass().add("btn-success");
            saveBtn.setOnAction(e -> {
                SelectOption selected = assignBox.getValue();
                if (selected == null || studentStatusControls.isEmpty()) {
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText("Select an assigned class with enrolled students first.");
                    return;
                }
                LocalDate sessionDate = datePicker.getValue() != null ? datePicker.getValue() : LocalDate.now();
                JsonNode a = selected.payload();

                Map<String, Object> sessionPayload = new LinkedHashMap<>();
                sessionPayload.put("academicUnitId", UiComponents.firstText(a, "academicUnitId"));
                String periodId = UiComponents.firstText(a, "academicPeriodId");
                if (!"-".equals(periodId)) sessionPayload.put("academicPeriodId", periodId);
                String subjectId = UiComponents.firstText(a, "subjectId");
                if (!"-".equals(subjectId)) sessionPayload.put("subjectId", subjectId);
                sessionPayload.put("sessionDate", sessionDate.toString());
                sessionPayload.put("sessionType", sessionTypeBox.getValue());

                List<Map<String, Object>> entries = new ArrayList<>();
                studentStatusControls.forEach((studentId, statusBox) -> {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("studentId", studentId);
                    entry.put("status", statusBox.getValue());
                    String rem = studentRemarkControls.get(studentId).getText().trim();
                    if (!rem.isEmpty()) entry.put("remarks", rem);
                    entries.add(entry);
                });

                saveBtn.setDisable(true);
                feedback.getStyleClass().setAll("muted-label");
                feedback.setText("Saving attendance to PostgreSQL...");

                UiComponents.runAsync(() -> {
                    JsonNode createdSession = api.createTeacherAttendanceSession(sessionPayload);
                    String sessionId = UiComponents.firstText(createdSession, "id");
                    Map<String, Object> batch = new LinkedHashMap<>();
                    batch.put("entries", entries);
                    batch.put("markSessionCompleted", true);
                    return api.submitTeacherAttendanceRecords(sessionId, batch);
                }, summary -> {
                    saveBtn.setDisable(false);
                    UiComponents.showInfo("Attendance Saved!",
                            "Recorded " + summary.path("totalStudents").asLong(entries.size()) + " students ("
                                    + summary.path("presentCount").asLong(0) + " Present, "
                                    + summary.path("absentCount").asLong(0) + " Absent).");
                    loadAttendanceInto(host);
                }, err -> {
                    saveBtn.setDisable(false);
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText(err.getMessage());
                });
            });

            GridPane controls = new GridPane();
            controls.setHgap(12);
            controls.setVgap(10);
            for (int c = 0; c < 3; c++) {
                javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
                cc.setPercentWidth(c == 0 ? 50 : 25);
                controls.getColumnConstraints().add(cc);
            }
            controls.add(UiComponents.formField("Assigned Class & Subject", assignBox), 0, 0);
            controls.add(UiComponents.formField("Session Date", datePicker), 1, 0);
            controls.add(UiComponents.formField("Session Type", sessionTypeBox), 2, 0);

            VBox registerCard = UiComponents.glassCard("📋 Mark Class Attendance", new VBox(12, controls, rosterBox, feedback, saveBtn));

            TableView<JsonNode> historyTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Date", n -> UiComponents.firstText(n, "sessionDate"), 105),
                    new UiComponents.ColumnSpec("Class", n -> UiComponents.firstText(n, "unitLabel"), 125),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subjectLabel"), 135),
                    new UiComponents.ColumnSpec("Type", n -> UiComponents.firstText(n, "sessionType"), 90),
                    new UiComponents.ColumnSpec("Total", n -> UiComponents.firstText(n, "totalStudents"), 65),
                    new UiComponents.ColumnSpec("Present", n -> UiComponents.firstText(n, "presentCount"), 70),
                    new UiComponents.ColumnSpec("Absent", n -> UiComponents.firstText(n, "absentCount"), 70),
                    new UiComponents.ColumnSpec("Rate %", n -> UiComponents.firstText(n, "attendancePercentage") + "%", 75)
            ), sessions, "No attendance sessions recorded yet.");

            page.getChildren().addAll(registerCard, UiComponents.glassCard("🕒 Attendance History (" + sessions.size() + ")", historyTable));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load Teacher Attendance", ex)));
    }

    public Node buildMarksView() {
        StackPane host = new StackPane(UiComponents.loadingBox("Loading marks entry & class performance..."));
        loadMarksInto(host);
        return host;
    }

    private void loadMarksInto(StackPane host) {
        UiComponents.runAsync(api::getTeacherPortalOverview, data -> {
            List<JsonNode> students = UiComponents.extractList(data.path("students"));
            List<JsonNode> components = UiComponents.extractList(data.path("assessmentComponents"));
            List<JsonNode> exams = UiComponents.extractList(data.path("examinations"));
            List<JsonNode> performance = UiComponents.extractList(data.path("classPerformance"));

            VBox page = new VBox(16);
            page.getChildren().add(UiComponents.heroBanner(
                    "Marks Entry & Class Performance",
                    "Record assessment scores for students enrolled in your assigned classes and subjects."
            ));

            ComboBox<SelectOption> studentBox = new ComboBox<>();
            studentBox.setMaxWidth(Double.MAX_VALUE);
            for (JsonNode st : students) {
                String label = UiComponents.firstText(st, "firstName") + " " + UiComponents.firstText(st, "lastName")
                        + " (" + UiComponents.firstText(st, "admissionNumber") + ")";
                studentBox.getItems().add(new SelectOption(UiComponents.firstText(st, "enrollmentId"), label, st));
            }
            if (!studentBox.getItems().isEmpty()) studentBox.setValue(studentBox.getItems().get(0));

            ComboBox<SelectOption> compBox = new ComboBox<>();
            compBox.setMaxWidth(Double.MAX_VALUE);
            for (JsonNode c : components) {
                String label = UiComponents.firstText(c, "componentName")
                        + " (Max: " + UiComponents.firstText(c, "maximumMarks") + ")";
                compBox.getItems().add(new SelectOption(UiComponents.firstText(c, "id"), label, c));
            }
            if (!compBox.getItems().isEmpty()) compBox.setValue(compBox.getItems().get(0));

            ComboBox<SelectOption> examBox = new ComboBox<>();
            examBox.setMaxWidth(Double.MAX_VALUE);
            examBox.getItems().add(new SelectOption("", "None (General Assessment)", null));
            for (JsonNode ex : exams) {
                String label = UiComponents.firstText(ex, "examName") + " (" + UiComponents.firstText(ex, "examType") + ")";
                examBox.getItems().add(new SelectOption(UiComponents.firstText(ex, "id"), label, ex));
            }
            examBox.setValue(examBox.getItems().get(0));

            TextField scoreField = new TextField();
            scoreField.setPromptText("e.g. 84.5");
            TextField remarkField = new TextField();
            remarkField.setPromptText("e.g. Strong analytical performance");
            Label feedback = new Label();

            Button saveBtn = new Button("💾 Submit Marks");
            saveBtn.getStyleClass().add("btn-primary");
            saveBtn.setOnAction(e -> {
                if (studentBox.getValue() == null || compBox.getValue() == null) {
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText("A student enrollment and assessment component are required.");
                    return;
                }
                BigDecimal marks;
                try {
                    marks = new BigDecimal(scoreField.getText().trim());
                    if (marks.compareTo(BigDecimal.ZERO) < 0) {
                        throw new NumberFormatException("Negative score");
                    }
                } catch (Exception ex) {
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText("Enter a valid non-negative numeric mark.");
                    return;
                }

                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("enrollmentId", studentBox.getValue().id());
                payload.put("assessmentComponentId", compBox.getValue().id());
                if (examBox.getValue() != null && !examBox.getValue().id().isBlank()) {
                    payload.put("examinationId", examBox.getValue().id());
                }
                payload.put("marksObtained", marks);
                if (!remarkField.getText().isBlank()) {
                    payload.put("remarks", remarkField.getText().trim());
                }

                saveBtn.setDisable(true);
                feedback.getStyleClass().setAll("muted-label");
                feedback.setText("Saving marks to PostgreSQL...");

                UiComponents.runAsync(() -> api.enterTeacherMarks(payload), saved -> {
                    saveBtn.setDisable(false);
                    scoreField.clear();
                    remarkField.clear();
                    feedback.getStyleClass().setAll("success-label");
                    feedback.setText("Marks saved (" + UiComponents.firstText(saved, "marksObtained")
                            + " / " + UiComponents.firstText(saved, "maximumMarks") + ").");
                    loadMarksInto(host);
                }, err -> {
                    saveBtn.setDisable(false);
                    feedback.getStyleClass().setAll("error-label");
                    feedback.setText(err.getMessage());
                });
            });

            GridPane grid = new GridPane();
            grid.setHgap(12);
            grid.setVgap(10);
            for (int c = 0; c < 2; c++) {
                javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
                cc.setPercentWidth(50);
                grid.getColumnConstraints().add(cc);
            }
            grid.add(UiComponents.formField("Student Enrollment *", studentBox), 0, 0);
            grid.add(UiComponents.formField("Assessment Component *", compBox), 1, 0);
            grid.add(UiComponents.formField("Examination (Optional)", examBox), 0, 1);
            grid.add(UiComponents.formField("Marks Obtained *", scoreField), 1, 1);
            grid.add(UiComponents.formField("Teacher Remarks", remarkField), 0, 2, 2, 1);

            VBox formCard = UiComponents.glassCard("📝 Enter Student Marks", new VBox(10, grid, feedback, saveBtn));

            TableView<JsonNode> perfTable = UiComponents.buildTable(List.of(
                    new UiComponents.ColumnSpec("Student", n -> UiComponents.firstText(n, "studentName"), 155),
                    new UiComponents.ColumnSpec("Adm No.", n -> UiComponents.firstText(n, "admissionNumber"), 115),
                    new UiComponents.ColumnSpec("Class", n -> UiComponents.firstText(n, "unitLabel"), 105),
                    new UiComponents.ColumnSpec("Subject", n -> UiComponents.firstText(n, "subjectName"), 130),
                    new UiComponents.ColumnSpec("Score", n -> UiComponents.firstText(n, "totalScore"), 70),
                    new UiComponents.ColumnSpec("Grade", n -> UiComponents.firstText(n, "gradeLabel"), 65),
                    new UiComponents.ColumnSpec("Pass/Fail", n -> UiComponents.firstText(n, "passStatus"), 80),
                    new UiComponents.ColumnSpec("Status", n -> UiComponents.firstText(n, "status"), 85)
            ), performance, "No calculated class performance results yet.");

            page.getChildren().addAll(formCard, UiComponents.glassCard("📊 Class Performance (" + performance.size() + ")", perfTable));
            host.getChildren().setAll(page);
        }, ex -> host.getChildren().setAll(errorCard("Unable to load Teacher Marks", ex)));
    }

    private Node errorCard(String title, Throwable ex) {
        Label msg = new Label(ex.getMessage() != null ? ex.getMessage() : "Unexpected error communicating with backend.");
        msg.getStyleClass().add("error-label");
        msg.setWrapText(true);
        Button retry = new Button("Retry");
        retry.getStyleClass().add("btn-primary");
        retry.setOnAction(e -> navigate.accept("tea-overview"));
        return UiComponents.glassCard("⚠️ " + title, new VBox(10, msg, retry));
    }
}
