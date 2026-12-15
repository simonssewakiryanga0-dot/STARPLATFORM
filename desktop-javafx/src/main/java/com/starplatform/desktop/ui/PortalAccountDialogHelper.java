package com.starplatform.desktop.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.starplatform.desktop.api.StarApiClient;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reusable School Admin modal dialog for provisioning, resetting passwords,
 * and suspending/reactivating Teacher and Student portal login accounts.
 * One-time temporary passwords are shown once with a Copy button and never re-fetched.
 */
public final class PortalAccountDialogHelper {

    private PortalAccountDialogHelper() {}

    public static void open(
            StarApiClient api,
            String entityType,
            String entityId,
            String displayName,
            String defaultUsername,
            String defaultEmail,
            Runnable onChanged
    ) {
        boolean isTeacher = "TEACHER".equalsIgnoreCase(entityType);
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle((isTeacher ? "Teacher" : "Student") + " Portal Login — " + displayName);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().setPrefWidth(520);

        StackPane host = new StackPane(UiComponents.loadingBox("Checking portal login status..."));
        host.setPadding(new Insets(10));
        dialog.getDialogPane().setContent(host);

        Runnable[] reloadRef = new Runnable[1];
        reloadRef[0] = () -> {
            host.getChildren().setAll(UiComponents.loadingBox("Loading portal login status..."));
            UiComponents.runAsync(
                    () -> isTeacher ? api.getTeacherPortalAccount(entityId) : api.getStudentPortalAccount(entityId),
                    status -> host.getChildren().setAll(buildContent(
                            api, isTeacher, entityId, displayName, defaultUsername, defaultEmail, status, reloadRef[0], onChanged)),
                    err -> {
                        Label lbl = new Label("Failed to load portal account: " + err.getMessage());
                        lbl.getStyleClass().add("error-label");
                        lbl.setWrapText(true);
                        host.getChildren().setAll(lbl);
                    }
            );
        };

        reloadRef[0].run();
        dialog.showAndWait();
    }

    private static VBox buildContent(
            StarApiClient api,
            boolean isTeacher,
            String entityId,
            String displayName,
            String defaultUsername,
            String defaultEmail,
            JsonNode status,
            Runnable reload,
            Runnable onChanged
    ) {
        boolean linked = status.path("linked").asBoolean(false);
        VBox box = new VBox(12);
        box.setPadding(new Insets(6));

        Label header = new Label(displayName + (linked ? "  •  PORTAL ACCOUNT LINKED" : "  •  NOT PROVISIONED"));
        header.getStyleClass().add("card-title");
        box.getChildren().add(header);

        if (!linked) {
            Label hint = new Label("Provision a portal login account so this " + (isTeacher ? "teacher" : "student")
                    + " can sign in on Web, Desktop, and Mobile. Leave password blank to auto-generate a strong temporary password.");
            hint.getStyleClass().add("muted-label");
            hint.setWrapText(true);

            TextField usernameField = new TextField("-".equals(defaultUsername) ? "" : defaultUsername);
            usernameField.setPromptText(isTeacher ? "Staff ID / Username" : "Admission No. / Username");
            TextField emailField = new TextField("-".equals(defaultEmail) ? "" : defaultEmail);
            emailField.setPromptText("Optional login email");
            PasswordField pwdField = new PasswordField();
            pwdField.setPromptText("Leave blank to auto-generate strong password");

            ComboBox<String> roleBox = new ComboBox<>(FXCollections.observableArrayList(
                    isTeacher ? List.of("TEACHER", "LECTURER", "INSTRUCTOR") : List.of("STUDENT")));
            roleBox.setValue(isTeacher ? "TEACHER" : "STUDENT");
            roleBox.setMaxWidth(Double.MAX_VALUE);

            Label feedback = new Label();
            feedback.setWrapText(true);

            Button provisionBtn = new Button("🔑 Provision Portal Login");
            provisionBtn.getStyleClass().add("btn-success");
            provisionBtn.setOnAction(e -> {
                Map<String, Object> payload = new LinkedHashMap<>();
                if (!usernameField.getText().isBlank()) payload.put("username", usernameField.getText().trim());
                if (!emailField.getText().isBlank()) payload.put("email", emailField.getText().trim());
                if (!pwdField.getText().isBlank()) payload.put("temporaryPassword", pwdField.getText());
                if (isTeacher) payload.put("roleName", roleBox.getValue());

                provisionBtn.setDisable(true);
                feedback.getStyleClass().setAll("muted-label");
                feedback.setText("Provisioning portal login...");

                UiComponents.runAsync(
                        () -> isTeacher
                                ? api.provisionTeacherPortalAccount(entityId, payload)
                                : api.provisionStudentPortalAccount(entityId, payload),
                        creds -> {
                            provisionBtn.setDisable(false);
                            showOneTimeCredentialsDialog(displayName, creds);
                            if (onChanged != null) onChanged.run();
                            reload.run();
                        },
                        err -> {
                            provisionBtn.setDisable(false);
                            feedback.getStyleClass().setAll("error-label");
                            feedback.setText(err.getMessage());
                        }
                );
            });

            box.getChildren().addAll(
                    hint,
                    UiComponents.formField("Username", usernameField),
                    UiComponents.formField("Email (Optional)", emailField),
                    UiComponents.formField("Temporary Password (Optional)", pwdField)
            );
            if (isTeacher) {
                box.getChildren().add(UiComponents.formField("Portal Role", roleBox));
            }
            box.getChildren().addAll(feedback, provisionBtn);
            return box;
        }

        // Already Linked View
        String accountStatus = UiComponents.firstText(status, "accountStatus");
        String membershipStatus = UiComponents.firstText(status, "membershipStatus");
        boolean isActive = "ACTIVE".equalsIgnoreCase(accountStatus) && "ACTIVE".equalsIgnoreCase(membershipStatus);

        VBox summary = new VBox(5,
                new Label("Username: " + UiComponents.firstText(status, "username")),
                new Label("Email: " + UiComponents.firstText(status, "email")),
                new Label("Role: " + UiComponents.firstText(status, "roleName")),
                new Label("Account Status: " + accountStatus + "  |  Membership: " + membershipStatus),
                new Label("Last Login: " + UiComponents.shortTimestamp(UiComponents.firstText(status, "lastLoginAt")))
        );
        summary.getStyleClass().add("preview-sheet");

        PasswordField resetPwdField = new PasswordField();
        resetPwdField.setPromptText("Leave blank to auto-generate a new temporary password");
        Label feedback = new Label();
        feedback.setWrapText(true);

        Button resetBtn = new Button("🔄 Reset Password");
        resetBtn.getStyleClass().add("btn-primary");
        resetBtn.setOnAction(e -> {
            Map<String, Object> payload = new LinkedHashMap<>();
            if (!resetPwdField.getText().isBlank()) {
                payload.put("temporaryPassword", resetPwdField.getText());
            }
            resetBtn.setDisable(true);
            UiComponents.runAsync(
                    () -> isTeacher
                            ? api.resetTeacherPortalPassword(entityId, payload)
                            : api.resetStudentPortalPassword(entityId, payload),
                    creds -> {
                        resetBtn.setDisable(false);
                        resetPwdField.clear();
                        showOneTimeCredentialsDialog(displayName + " (Password Reset)", creds);
                        reload.run();
                    },
                    err -> {
                        resetBtn.setDisable(false);
                        feedback.getStyleClass().setAll("error-label");
                        feedback.setText(err.getMessage());
                    }
            );
        });

        String targetStatus = isActive ? "SUSPENDED" : "ACTIVE";
        Button toggleStatusBtn = new Button(isActive ? "⛔ Suspend Access" : "✅ Reactivate Access");
        toggleStatusBtn.getStyleClass().add(isActive ? "btn-danger" : "btn-success");
        toggleStatusBtn.setOnAction(e -> {
            toggleStatusBtn.setDisable(true);
            UiComponents.runAsync(
                    () -> isTeacher
                            ? api.updateTeacherPortalAccountStatus(entityId, targetStatus)
                            : api.updateStudentPortalAccountStatus(entityId, targetStatus),
                    updated -> {
                        toggleStatusBtn.setDisable(false);
                        if (onChanged != null) onChanged.run();
                        reload.run();
                    },
                    err -> {
                        toggleStatusBtn.setDisable(false);
                        feedback.getStyleClass().setAll("error-label");
                        feedback.setText(err.getMessage());
                    }
            );
        });

        HBox actions = new HBox(10, resetBtn, toggleStatusBtn);
        box.getChildren().addAll(
                summary,
                UiComponents.formField("New Temporary Password (Optional)", resetPwdField),
                feedback,
                actions
        );
        return box;
    }

    private static void showOneTimeCredentialsDialog(String title, JsonNode creds) {
        String username = UiComponents.firstText(creds, "username");
        String email = UiComponents.firstText(creds, "email");
        String role = UiComponents.firstText(creds, "roleName");
        String tempPwd = UiComponents.firstText(creds, "temporaryPassword");

        String text = "STAR PLATFORM Portal Credentials — " + title + "\n"
                + "Username: " + username + "\n"
                + ("-".equals(email) ? "" : "Email: " + email + "\n")
                + "Role: " + role + "\n"
                + "Temporary Password: " + tempPwd + "\n\n"
                + "Save or share these credentials now. The plaintext password cannot be viewed again.";

        Dialog<Void> dlg = new Dialog<>();
        dlg.setTitle("One-Time Portal Credentials");
        dlg.getDialogPane().getButtonTypes().add(ButtonType.OK);

        TextArea area = new TextArea(text);
        area.setEditable(false);
        area.setWrapText(true);
        area.setPrefRowCount(7);

        Button copyBtn = new Button("📋 Copy Credentials to Clipboard");
        copyBtn.getStyleClass().add("btn-primary");
        copyBtn.setOnAction(e -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(text);
            Clipboard.getSystemClipboard().setContent(content);
            copyBtn.setText("✅ Copied to Clipboard");
        });

        VBox body = new VBox(10, area, copyBtn);
        body.setPadding(new Insets(8));
        dlg.getDialogPane().setContent(body);
        dlg.showAndWait();
    }
}
