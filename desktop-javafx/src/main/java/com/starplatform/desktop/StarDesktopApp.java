package com.starplatform.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.starplatform.desktop.api.StarApiClient;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.InputStream;

/**
 * STAR PLATFORM JavaFX 21 Desktop Application.
 * Adapts smoothly across desktop and laptop window sizes using responsive BorderPane + FlowPane
 * layouts, uses the exact original STAR PLATFORM logo, and consumes /api/v1 over HTTP.
 */
public class StarDesktopApp extends Application {

    private final StarApiClient apiClient = new StarApiClient(
            System.getProperty("star.api.url", "http://localhost:8080/api/v1")
    );

    private Stage primaryStage;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        stage.setTitle("STAR PLATFORM — Learn • Manage • Excel");
        stage.setMinWidth(820);
        stage.setMinHeight(580);
        showLoginScene();
        stage.show();
    }

    private void showLoginScene() {
        VBox root = new VBox(16);
        root.setAlignment(Pos.CENTER);
        root.getStyleClass().add("login-root");
        root.setPadding(new Insets(32));

        ImageView logoView = loadOfficialLogo(150);

        VBox card = new VBox(12);
        card.setMaxWidth(400);
        card.getStyleClass().add("login-card");
        card.setPadding(new Insets(28));

        Label heading = new Label("Welcome Back");
        heading.getStyleClass().add("login-title");
        Label subtitle = new Label("Log in to your school via STAR PLATFORM Desktop");
        subtitle.getStyleClass().add("login-subtitle");

        TextField identifierField = new TextField();
        identifierField.setPromptText("VU-SF-1024 or email@school.ac.ug");
        PasswordField passwordField = new PasswordField();
        passwordField.setPromptText("Password");

        Label statusLabel = new Label();
        statusLabel.getStyleClass().add("error-label");

        Button loginBtn = new Button("Login");
        loginBtn.getStyleClass().add("btn-primary");
        loginBtn.setMaxWidth(Double.MAX_VALUE);

        loginBtn.setOnAction(e -> {
            String id = identifierField.getText().trim();
            String pwd = passwordField.getText();
            if (id.isEmpty() || pwd.isEmpty()) {
                statusLabel.setText("Please enter your Registration Number/Email and Password.");
                return;
            }
            loginBtn.setDisable(true);
            statusLabel.setText("Signing in...");
            new Thread(() -> {
                try {
                    JsonNode authData = apiClient.login(id, pwd);
                    Platform.runLater(() -> showDashboardScene(authData));
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        statusLabel.setText("Login failed: " + ex.getMessage());
                        loginBtn.setDisable(false);
                    });
                }
            }).start();
        });

        card.getChildren().addAll(
                heading, subtitle,
                new Label("Registration Number / Username"), identifierField,
                new Label("Password"), passwordField,
                statusLabel, loginBtn
        );

        if (logoView != null) {
            root.getChildren().add(logoView);
        }
        root.getChildren().add(card);

        Scene scene = new Scene(root, 1080, 700);
        attachStylesheet(scene);
        primaryStage.setScene(scene);
    }

    private void showDashboardScene(JsonNode authData) {
        JsonNode user = authData.path("user");
        boolean isSuperAdmin = user.path("superAdmin").asBoolean(false);
        String schoolName = user.path("institution").path("name").asText("Registered School");

        BorderPane layout = new BorderPane();
        layout.getStyleClass().add("app-root");

        // Glossy Royal Blue Left Sidebar
        VBox sidebar = new VBox(8);
        sidebar.setPrefWidth(240);
        sidebar.setPadding(new Insets(18, 14, 18, 14));
        sidebar.getStyleClass().add("sidebar");

        ImageView logoView = loadOfficialLogo(128);
        if (logoView != null) {
            VBox logoBox = new VBox(logoView);
            logoBox.setAlignment(Pos.CENTER);
            logoBox.setPadding(new Insets(0, 0, 12, 0));
            sidebar.getChildren().add(logoBox);
        }

        Button dashBtn = new Button("Dashboard");
        dashBtn.getStyleClass().add("nav-btn-active");
        dashBtn.setMaxWidth(Double.MAX_VALUE);

        Button logoutBtn = new Button("Logout");
        logoutBtn.getStyleClass().add("btn-danger");
        logoutBtn.setMaxWidth(Double.MAX_VALUE);
        logoutBtn.setOnAction(e -> {
            apiClient.logout();
            showLoginScene();
        });

        VBox spacer = new VBox();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        sidebar.getChildren().addAll(dashBtn, spacer, logoutBtn);

        // Role-Isolated Top Bar
        HBox topbar = new HBox(16);
        topbar.setAlignment(Pos.CENTER_LEFT);
        topbar.setPadding(new Insets(14, 24, 14, 24));
        topbar.getStyleClass().add("topbar");

        Label brandLabel = new Label(isSuperAdmin ? "STAR PLATFORM — Multi-School Management System" : schoolName);
        brandLabel.getStyleClass().add("topbar-title");
        Label userLabel = new Label("Welcome, " + user.path("firstName").asText("User"));
        userLabel.getStyleClass().add("pill-badge");

        HBox topSpacer = new HBox();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);
        topbar.getChildren().addAll(brandLabel, topSpacer, userLabel);

        // Responsive FlowPane Dashboard Cards (wraps automatically when window resizes!)
        FlowPane kpiFlow = new FlowPane(16, 16);
        kpiFlow.setPadding(new Insets(24));
        kpiFlow.getChildren().addAll(
                kpiCard(isSuperAdmin ? "Role: Super Admin" : "School: " + schoolName, "Authenticated via /api/v1", "kpi-blue"),
                kpiCard("Multi-Tenant Isolation", "PostgreSQL RLS Active", "kpi-red"),
                kpiCard("Client Mode", "JavaFX 21 Desktop", "kpi-green")
        );

        BorderPane center = new BorderPane();
        center.setTop(topbar);
        center.setCenter(kpiFlow);

        layout.setLeft(sidebar);
        layout.setCenter(center);

        Scene scene = new Scene(layout, 1180, 740);
        attachStylesheet(scene);
        primaryStage.setScene(scene);
    }

    private VBox kpiCard(String title, String subtitle, String styleClass) {
        VBox box = new VBox(6);
        box.setPrefWidth(260);
        box.setPadding(new Insets(18));
        box.getStyleClass().addAll("kpi-card", styleClass);
        Label t = new Label(title);
        t.getStyleClass().add("kpi-title");
        Label s = new Label(subtitle);
        s.getStyleClass().add("kpi-sub");
        box.getChildren().addAll(t, s);
        return box;
    }

    private ImageView loadOfficialLogo(double width) {
        try (InputStream is = getClass().getResourceAsStream("/brand/star-platform-logo.jpg")) {
            if (is == null) return null;
            ImageView iv = new ImageView(new Image(is));
            iv.setPreserveRatio(true);
            iv.setFitWidth(width);
            return iv;
        } catch (Exception ex) {
            return null;
        }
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
