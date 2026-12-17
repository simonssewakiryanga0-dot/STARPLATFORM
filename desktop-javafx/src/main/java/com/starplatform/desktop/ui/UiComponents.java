package com.starplatform.desktop.ui;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.io.InputStream;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Reusable Glossy Royal Blue / Star Red / Frosted Glass UI builders for STAR PLATFORM Desktop.
 */
public final class UiComponents {

    public static final String OFFICIAL_LOGO_RESOURCE = "/brand/star-platform-logo.jpg";
    private static final int[] APP_ICON_SIZES = {16, 24, 32, 48, 64, 128, 256};

    private UiComponents() {}

    /**
     * Loads multi-resolution variants of the official STAR PLATFORM logo for Windows Taskbar,
     * Alt+Tab switcher, and Window Title Bar icons.
     */
    public static List<Image> loadAppIcons() {
        List<Image> icons = new ArrayList<>();
        var logoUrl = UiComponents.class.getResource(OFFICIAL_LOGO_RESOURCE);
        if (logoUrl == null) {
            return icons;
        }
        String externalForm = logoUrl.toExternalForm();
        for (int size : APP_ICON_SIZES) {
            try {
                Image img = new Image(externalForm, size, size, true, true);
                if (!img.isError()) {
                    icons.add(img);
                }
            } catch (Exception ignored) {
                // Skip individual resolution if unavailable
            }
        }
        return icons;
    }

    /**
     * Applies the official STAR PLATFORM logo to any JavaFX Stage so it displays crisply
     * in the Windows Taskbar, Alt+Tab switcher, and top-left window title bar.
     */
    public static void applyAppIcon(javafx.stage.Stage stage) {
        if (stage == null) {
            return;
        }
        List<Image> icons = loadAppIcons();
        if (!icons.isEmpty()) {
            stage.getIcons().setAll(icons);
        }
    }

    /**
     * Applies the official STAR PLATFORM logo to any Alert or Dialog window.
     */
    public static void applyAppIcon(Alert alert, javafx.stage.Window owner) {
        if (alert == null) {
            return;
        }
        if (owner != null) {
            alert.initOwner(owner);
        }
        if (alert.getDialogPane() != null && alert.getDialogPane().getScene() != null
                && alert.getDialogPane().getScene().getWindow() instanceof javafx.stage.Stage dialogStage) {
            applyAppIcon(dialogStage);
        }
    }

    @FunctionalInterface
    public interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    public record ColumnSpec(String header, Function<JsonNode, String> extractor, double minWidth) {
        public ColumnSpec(String header, Function<JsonNode, String> extractor) {
            this(header, extractor, 100);
        }
    }

    public static <T> void runAsync(ThrowingSupplier<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        Thread thread = new Thread(() -> {
            try {
                T result = work.get();
                Platform.runLater(() -> onSuccess.accept(result));
            } catch (Throwable ex) {
                Platform.runLater(() -> onError.accept(ex));
            }
        }, "star-api-worker");
        thread.setDaemon(true);
        thread.start();
    }

    public static StackPane framedOfficialLogo(double width) {
        StackPane frame = new StackPane();
        frame.getStyleClass().add("logo-frame");
        ImageView iv = loadOfficialLogo(width);
        if (iv != null) {
            frame.getChildren().add(iv);
        }
        return frame;
    }

    public static ImageView loadOfficialLogo(double width) {
        try (InputStream is = UiComponents.class.getResourceAsStream("/brand/star-platform-logo.jpg")) {
            if (is == null) return null;
            ImageView iv = new ImageView(new Image(is));
            iv.setPreserveRatio(true);
            iv.setSmooth(true);
            iv.setFitWidth(width);
            return iv;
        } catch (Exception ex) {
            return null;
        }
    }

    public static HBox welcomeBanner(String iconText, String title, String subtitle, Node... rightActions) {
        Label icon = new Label(iconText);
        icon.setStyle("-fx-font-size: 30px;");
        StackPane iconWrap = new StackPane(icon);
        iconWrap.setMinWidth(48);

        VBox textBox = new VBox(3);
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("welcome-title");
        Label subLabel = new Label(subtitle);
        subLabel.getStyleClass().add("welcome-subtitle");
        subLabel.setWrapText(true);
        textBox.getChildren().addAll(titleLabel, subLabel);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox banner = new HBox(14, iconWrap, textBox, spacer);
        if (rightActions != null && rightActions.length > 0) {
            HBox actions = new HBox(8, rightActions);
            actions.setAlignment(Pos.CENTER_RIGHT);
            banner.getChildren().add(actions);
        }
        banner.setAlignment(Pos.CENTER_LEFT);
        banner.setPadding(new Insets(14, 20, 14, 20));
        banner.getStyleClass().add("welcome-banner");
        return banner;
    }

    public static HBox heroBanner(String title, String subtitle, Node... rightActions) {
        VBox textBox = new VBox(4);
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("hero-title");
        Label subLabel = new Label(subtitle);
        subLabel.getStyleClass().add("hero-subtitle");
        subLabel.setWrapText(true);
        textBox.getChildren().addAll(titleLabel, subLabel);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox banner = new HBox(12, textBox, spacer);
        if (rightActions != null && rightActions.length > 0) {
            HBox actions = new HBox(8, rightActions);
            actions.setAlignment(Pos.CENTER_RIGHT);
            banner.getChildren().add(actions);
        }
        banner.setAlignment(Pos.CENTER_LEFT);
        banner.setPadding(new Insets(16, 20, 16, 20));
        banner.getStyleClass().add("hero-banner");
        return banner;
    }

    /**
     * Glossy 3D KPI Card matching the mockup's alternating Blue / Red / Blue / Red stat cards.
     */
    public static HBox glossyKpiCard(
            String iconGlyph,
            String value,
            String label,
            String actionLabel,
            String colorClass,
            Runnable onAction
    ) {
        Label icon = new Label(iconGlyph);
        icon.getStyleClass().add("kpi-icon-text");
        StackPane iconCircle = new StackPane(icon);
        iconCircle.getStyleClass().add("kpi-icon-circle");

        Label valLbl = new Label(value);
        valLbl.getStyleClass().add("kpi-value");

        Label titleLbl = new Label(label);
        titleLbl.getStyleClass().add("kpi-label");

        VBox textCol = new VBox(2, valLbl, titleLbl);
        if (actionLabel != null && !actionLabel.isBlank()) {
            Button pillBtn = new Button(actionLabel);
            pillBtn.getStyleClass().add("kpi-action-pill");
            if (onAction != null) {
                pillBtn.setOnAction(e -> onAction.run());
            }
            VBox.setMargin(pillBtn, new Insets(4, 0, 0, 0));
            textCol.getChildren().add(pillBtn);
        }

        HBox card = new HBox(14, iconCircle, textCol);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(14, 16, 14, 16));
        card.getStyleClass().addAll("kpi-card", colorClass);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    public static Button quickActionTile(String icon, String label, Runnable onClick) {
        Label ic = new Label(icon);
        ic.getStyleClass().add("quick-tile-icon");
        Label tx = new Label(label);
        tx.getStyleClass().add("quick-tile-label");
        tx.setWrapText(true);
        tx.setAlignment(Pos.CENTER);

        VBox box = new VBox(6, ic, tx);
        box.setAlignment(Pos.CENTER);

        Button btn = new Button();
        btn.setGraphic(box);
        btn.getStyleClass().add("quick-tile");
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setPrefHeight(82);
        btn.setOnAction(e -> onClick.run());
        return btn;
    }

    public static VBox glassCard(String title, Node content, Node... headerActions) {
        VBox card = new VBox(12);
        card.setPadding(new Insets(16));
        card.getStyleClass().add("glass-card");

        Label titleLbl = new Label(title);
        titleLbl.getStyleClass().add("card-title");

        HBox header = new HBox(10, titleLbl);
        header.setAlignment(Pos.CENTER_LEFT);
        if (headerActions != null && headerActions.length > 0) {
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            header.getChildren().add(spacer);
            header.getChildren().addAll(headerActions);
        }

        card.getChildren().addAll(header, content);
        return card;
    }

    public static VBox miniStat(String icon, String value, String label) {
        Label ic = new Label(icon);
        ic.setStyle("-fx-font-size: 18px;");
        Label val = new Label(value);
        val.getStyleClass().add("mini-stat-val");
        Label lbl = new Label(label);
        lbl.getStyleClass().add("mini-stat-lbl");

        VBox box = new VBox(3, ic, val, lbl);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("mini-stat");
        HBox.setHgrow(box, Priority.ALWAYS);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    public static TableView<JsonNode> buildTable(List<ColumnSpec> specs, List<JsonNode> rows, String emptyMessage) {
        TableView<JsonNode> table = new TableView<>();
        table.getStyleClass().add("star-table");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label(emptyMessage));
        table.setMinHeight(240);
        table.setPrefHeight(340);

        for (ColumnSpec spec : specs) {
            TableColumn<JsonNode, String> col = new TableColumn<>(spec.header());
            col.setMinWidth(spec.minWidth());
            col.setCellValueFactory(cell -> {
                String val = spec.extractor().apply(cell.getValue());
                return new SimpleStringProperty(val == null || val.isBlank() ? "-" : val);
            });
            table.getColumns().add(col);
        }

        table.setItems(FXCollections.observableArrayList(rows));
        return table;
    }

    public static VBox loadingBox(String message) {
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(38, 38);
        Label label = new Label(message);
        label.getStyleClass().add("muted-label");
        VBox box = new VBox(12, spinner, label);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(60));
        return box;
    }

    public static VBox formField(String labelText, Node input) {
        Label lbl = new Label(labelText);
        lbl.getStyleClass().add("field-label");
        return new VBox(5, lbl, input);
    }

    public static List<JsonNode> extractList(JsonNode dataNode) {
        List<JsonNode> result = new ArrayList<>();
        if (dataNode == null || dataNode.isMissingNode() || dataNode.isNull()) {
            return result;
        }
        JsonNode arrayNode = dataNode.isArray() ? dataNode : dataNode.path("items");
        if (arrayNode.isArray()) {
            arrayNode.forEach(result::add);
        }
        return result;
    }

    public static String firstText(JsonNode node, String... fieldNames) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "-";
        }
        for (String name : fieldNames) {
            JsonNode child = node.path(name);
            if (!child.isMissingNode() && !child.isNull()) {
                String text = child.asText("");
                if (!text.isBlank()) {
                    return text;
                }
            }
        }
        return "-";
    }

    public static String formatMoney(JsonNode amountNode, String currencyCode) {
        String currency = (currencyCode == null || currencyCode.isBlank()) ? "UGX" : currencyCode;
        double amount = amountNode == null || amountNode.isMissingNode() || amountNode.isNull()
                ? 0.0
                : amountNode.asDouble(0.0);
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.US);
        nf.setMaximumFractionDigits(0);
        return currency + " " + nf.format(amount);
    }

    public static String shortTimestamp(String iso) {
        if (iso == null || iso.isBlank() || "-".equals(iso)) {
            return "-";
        }
        return iso.length() >= 19 ? iso.substring(0, 19).replace('T', ' ') : iso;
    }

    public static long extractTotalCount(JsonNode dataNode) {
        if (dataNode == null || dataNode.isMissingNode() || dataNode.isNull()) {
            return 0L;
        }
        JsonNode pagination = dataNode.path("pagination");
        if (pagination.isObject() && pagination.has("totalElements")) {
            return pagination.path("totalElements").asLong(0L);
        }
        if (dataNode.has("totalElements")) {
            return dataNode.path("totalElements").asLong(0L);
        }
        return extractList(dataNode).size();
    }

    public static void savePdfWithChooser(javafx.stage.Window ownerWindow, byte[] pdfBytes, String suggestedFilename) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            showError("Empty PDF", "The server returned an empty PDF document.");
            return;
        }
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("Save Official STAR PLATFORM PDF");
        chooser.setInitialFileName(suggestedFilename == null || suggestedFilename.isBlank() ? "document.pdf" : suggestedFilename);
        chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("PDF Document (*.pdf)", "*.pdf"));
        java.io.File target = chooser.showSaveDialog(ownerWindow);
        if (target == null) {
            return;
        }
        try {
            java.nio.file.Files.write(target.toPath(), pdfBytes);
            showInfo("PDF Saved", "Saved official PDF to:\n" + target.getAbsolutePath());
        } catch (Exception ex) {
            showError("Save Failed", "Unable to write PDF file: " + ex.getMessage());
        }
    }

    public static void showInfo(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        applyAppIcon(alert, null);
        alert.showAndWait();
    }

    public static void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        applyAppIcon(alert, null);
        alert.showAndWait();
    }
}
