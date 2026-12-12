package com.thesis.transfer.ui;

import com.thesis.transfer.application.ApplicationContext;
import com.thesis.transfer.application.RecoveryService;
import com.thesis.transfer.application.TransferService;
import com.thesis.transfer.model.*;
import com.thesis.transfer.transfer.TransferMonitor;
import java.io.File;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.util.Duration;

/** Presentation only: calls the application services and polls the transfer monitor. */
public class MainController {

    private final TransferService transfers;
    private final RecoveryService recovery;
    private final int maxRetries;
    private final ChunkMap chunkMap = new ChunkMap();
    private long seenVersion = -1;
    private long lastBytes;
    private long lastTick = System.nanoTime();
    private double speed;

    @FXML private TextField sourceField, destinationField;
    @FXML private ComboBox<String> chunkBox, threadBox, storageBox;
    @FXML private Spinner<Integer> retrySpinner;
    @FXML private CheckBox overwriteBox;
    @FXML private Button startButton, pauseButton, resumeButton, cancelButton, recoverButton;
    @FXML private ProgressBar progressBar;
    @FXML private Label statusLabel, detailLabel, configLabel, integrityLabel, recoveryLabel;
    @FXML private Label transferTime, recoveryTime, overhead, throughput, retransmitted, integrity;
    @FXML private VBox mapBox;
    @FXML private TableView<ChunkRecord> chunkTable;
    @FXML private TableView<TransferRecord> historyTable;
    @FXML private ListView<String> threadList, logList;

    public MainController(ApplicationContext context) {
        transfers = context.transfers();
        recovery = context.recovery();
        maxRetries = context.configuration().maxRetries();
    }

    @FXML
    private void initialize() {
        chunkBox.getItems().addAll("Automatic", "256 KiB", "1 MiB", "4 MiB", "8 MiB", "16 MiB", "64 MiB");
        threadBox.getItems().addAll("Automatic", "1", "2", "4", "8", "16", "32");
        storageBox.getItems().addAll("Detect", "SSD", "HDD", "PORTABLE");
        chunkBox.getSelectionModel().selectFirst();
        threadBox.getSelectionModel().selectFirst();
        storageBox.getSelectionModel().selectFirst();
        retrySpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 20, maxRetries));
        mapBox.getChildren().add(chunkMap);

        column(chunkTable, "Chunk", 70, r -> String.valueOf(r.chunk().index()));
        column(chunkTable, "Offset", 110, r -> String.valueOf(r.chunk().offset()));
        column(chunkTable, "Size", 90, r -> bytes(r.chunk().length()));
        column(chunkTable, "Status", 100, r -> r.status().name());
        column(chunkTable, "Attempts", 70, r -> String.valueOf(r.attempts()));
        column(chunkTable, "Expected SHA-256", 175, r -> r.chunk().expectedHash());
        column(chunkTable, "Received SHA-256", 175, r -> r.actualHash());
        column(chunkTable, "Last error", 200, r -> r.lastError() == null ? "" : r.lastError());

        column(historyTable, "File", 200, t -> String.valueOf(t.source.getFileName()));
        column(historyTable, "Status", 110, t -> t.status.name());
        column(historyTable, "Failure", 160, t -> t.failureType.name());
        column(historyTable, "Integrity", 100, t -> t.integrity);
        column(historyTable, "Destination", 280, t -> t.destination.toString());
        column(historyTable, "Message", 350, t -> t.message);
       // historyTable.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> updateButtons());

       // RESPONSIVE TABLE WIDTH
       chunkTable.setColumnResizePolicy(
               TableView.CONSTRAINED_RESIZE_POLICY);

       historyTable.setColumnResizePolicy(
               TableView.CONSTRAINED_RESIZE_POLICY);

    historyTable.getSelectionModel()
        .selectedItemProperty()
        .addListener((o, a, b) -> updateButtons());

        Timeline timer = new Timeline(new KeyFrame(Duration.millis(250), e -> refresh()));
        timer.setCycleCount(Timeline.INDEFINITE);
        timer.play();
        loadHistory();
        updateButtons();
    }

    private <T> void column(TableView<T> table, String title, double width, Function<T, String> value) {
        TableColumn<T, String> c = new TableColumn<>(title);
        c.setPrefWidth(width);
        c.setSortable(false);
        c.setCellValueFactory(d -> new ReadOnlyStringWrapper(value.apply(d.getValue())));
        table.getColumns().add(c);
    }

    @FXML
    private void chooseSource() {
        File f = new FileChooser().showOpenDialog(sourceField.getScene().getWindow());
        if (f != null) sourceField.setText(f.getAbsolutePath());
    }

    @FXML
    private void chooseDestination() {
        File f = new DirectoryChooser().showDialog(sourceField.getScene().getWindow());
        if (f != null) destinationField.setText(f.getAbsolutePath());
    }

    @FXML
    private void start() {
        if (sourceField.getText().isBlank() || destinationField.getText().isBlank()) {
            error("Choose a source file and a destination folder first.");
            return;
        }
        try {
            String chunk = chunkBox.getValue();
            long chunkSize = 0;
            if (!chunk.equals("Automatic")) {
                String[] parts = chunk.split(" ");
                chunkSize = Long.parseLong(parts[0]) << (parts[1].equals("KiB") ? 10 : 20);
            }
            int threads = threadBox.getValue().equals("Automatic") ? 0 : Integer.parseInt(threadBox.getValue());
            StorageType type = storageBox.getValue().equals("Detect") ? null : StorageType.valueOf(storageBox.getValue());
            watch(transfers.start(new TransferConfig(Path.of(sourceField.getText().trim()),
                    Path.of(destinationField.getText().trim()), chunkSize, threads, retrySpinner.getValue(),
                    overwriteBox.isSelected(), type)));
        } catch (InvalidPathException e) {
            error("That path is not valid: " + e.getInput());
        }
    }

    @FXML private void pause() { transfers.pause(); updateButtons(); }
    @FXML private void resume() { transfers.resume(); updateButtons(); }
    @FXML private void cancel() { transfers.cancel(); }

    @FXML
    private void recoverSelected() {
        TransferRecord t = historyTable.getSelectionModel().getSelectedItem();
        if (t != null) watch(recovery.recover(t.id));
    }

    @FXML
    private void exportCsv() {
        FileChooser chooser = new FileChooser();
        chooser.setInitialFileName("transfer-results.csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File f = chooser.showSaveDialog(sourceField.getScene().getWindow());
        if (f == null) return;
        CompletableFuture.runAsync(() -> {
            try {
                transfers.exportCsv(f.toPath());
                transfers.monitor().log("Exported results to " + f);
            } catch (Exception e) {
                Platform.runLater(() -> error("Export failed: " + e.getMessage()));
            }
        });
    }

    private void watch(CompletableFuture<TransferRecord> future) {
        seenVersion = -1;
        lastBytes = 0;
        speed = 0;
        updateButtons();
        future.whenComplete((result, failure) -> Platform.runLater(() -> {
            if (failure != null) {
                Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
                error(cause.getMessage());
            }
            refresh();
            loadHistory();
            updateButtons();
        }));
    }

    private void loadHistory() {
        CompletableFuture.supplyAsync(transfers::history).whenComplete((list, failure) -> Platform.runLater(() -> {
            if (failure == null) historyTable.getItems().setAll(list);
            updateButtons();
        }));
    }

    private void updateButtons() {
        boolean busy = transfers.isBusy();
        TransferRecord selected = historyTable.getSelectionModel().getSelectedItem();
        startButton.setDisable(busy);
        pauseButton.setDisable(!busy || transfers.isPaused());
        resumeButton.setDisable(!transfers.isPaused());
        cancelButton.setDisable(!busy);
        recoverButton.setDisable(busy || selected == null || !selected.status.isResumable());
    }

    private void refresh() {
        TransferMonitor monitor = transfers.monitor();
        var s = monitor.snapshot();
        long now = System.nanoTime();
        double seconds = (now - lastTick) / 1e9;
        double current = Math.max(0, s.bytesWritten() - lastBytes) / 1048576.0 / Math.max(seconds, 0.001);
        speed = transfers.isBusy() && !transfers.isPaused() ? 0.7 * speed + 0.3 * current : 0;
        lastBytes = s.bytesWritten();
        lastTick = now;

        boolean hashing = s.status() == TransferStatus.HASHING;
        double done = hashing ? s.hashedBytes() : s.verifiedBytes();
        progressBar.setVisible(s.totalBytes() > 0);
        progressBar.setProgress(s.totalBytes() > 0 ? done / s.totalBytes()
                : s.status() == TransferStatus.COMPLETED ? 1 : 0);
        statusLabel.setText(transfers.isPaused() ? "PAUSED" : s.totalBytes() == 0 && !transfers.isBusy()
                && s.message().isEmpty() ? "Ready" : s.status().name());
        detailLabel.setText((hashing ? "Hashed " : "Verified ") + bytes((long) done) + " of " + bytes(s.totalBytes())
                + String.format("   %.1f MiB/s", speed) + (s.message().isEmpty() ? "" : "   " + s.message()));
        configLabel.setText(s.configuration());
        recoveryLabel.setText("Recovery: " + s.recoveryStatus());
        integrityLabel.setText("Integrity: " + s.integrity());
        integrityLabel.getStyleClass().setAll("label", "badge",
                s.integrity().equals("PASS") ? "pass" : s.integrity().equals("FAIL") ? "fail" : "unknown");

        PerformanceMetrics m = s.metrics();
        transferTime.setText(m == null ? "-" : String.format("%.3f s", m.transferSeconds()));
        recoveryTime.setText(m == null ? "-" : String.format("%.3f s", m.recoverySeconds()));
        overhead.setText(m == null ? "-" : String.format(Locale.ROOT, "%.2f %%", m.recoveryOverheadPercent()));
        throughput.setText(m == null ? "-" : String.format("%.2f MiB/s", m.throughputMiBps()));
        retransmitted.setText(m == null ? "-" : bytes(m.retransmittedBytes()));
        integrity.setText(m == null ? "-" : m.integrity());

        threadList.getItems().setAll(s.workers().entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).toList());
        for (String event; (event = monitor.pollEvent()) != null; ) {
            logList.getItems().add(event);
            if (logList.getItems().size() > 2000) logList.getItems().remove(0);
            logList.scrollTo(logList.getItems().size() - 1);
        }
        if (s.chunkVersion() != seenVersion) {
            seenVersion = s.chunkVersion();
            showChunks(monitor.chunks());
        }
        updateButtons();
    }

    private void showChunks(List<ChunkRecord> records) {
        var items = chunkTable.getItems();
        if (items.size() != records.size()) {
            items.setAll(records);
        } else {
            for (int i = 0; i < records.size(); i++) {
                if (items.get(i) != records.get(i)) items.set(i, records.get(i));
            }
        }
        chunkMap.show(records);
    }

    private void error(String message) {
        new Alert(Alert.AlertType.ERROR, message, ButtonType.OK).show();
    }

    private static String shortHash(String h) { return h == null ? "" : h.substring(0, 16) + "…"; }

    private static String bytes(long n) {
        if (n < 1024) return n + " B";
        if (n < 1L << 20) return String.format("%.1f KiB", n / 1024.0);
        if (n < 1L << 30) return String.format("%.1f MiB", n / 1048576.0);
        return String.format("%.2f GiB", n / 1073741824.0);
    }
}
